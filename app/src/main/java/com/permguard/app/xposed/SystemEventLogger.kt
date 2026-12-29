package com.permguard.app.xposed

import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Process
import android.os.SystemClock
import com.permguard.app.BuildConfig
import com.permguard.app.model.SystemPaths
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * Ultra-lightweight asynchronous logger & status writer running inside system_server.
 * Aggregates burst calls within 1500ms into a single event with repeat `count` and `bg` flag,
 * flushes every 2s on a background thread, and caps disk usage < 240 KB.
 */
object SystemEventLogger {

    private const val DEDUPE_WINDOW_MS = 1500L
    private const val FLUSH_DELAY_MS = 2000L
    private const val MAX_FILE_BYTES = 240 * 1024L
    private const val KEEP_LINES_ON_ROTATE = 900

    private class PendingBurst(
        val pkg: String,
        val op: String,
        val action: String,
        val detail: String,
        val isBackground: Boolean,
        val firstMonoMs: Long,
        @Volatile var lastTsMs: Long,
        val count: AtomicInteger = AtomicInteger(1)
    )

    private val queue = ConcurrentLinkedQueue<String>()
    private val activeBursts = ConcurrentHashMap<String, PendingBurst>()
    private val flushScheduled = AtomicBoolean(false)
    private val hookStatuses = ConcurrentHashMap<String, String>()
    private val bootTimeMs = System.currentTimeMillis()

    @Volatile
    private var handler: Handler? = null

    @Volatile
    private var lastPolicyUpdatedMs: Long = 0L

    fun init() {
        try {
            val dir = File(SystemPaths.BASE_DIR)
            if (!dir.exists()) {
                dir.mkdirs()
                dir.setReadable(true, false)
                dir.setExecutable(true, false)
            }
            if (handler == null) {
                val thread = HandlerThread("PermGuardIO", Process.THREAD_PRIORITY_BACKGROUND)
                thread.start()
                handler = Handler(thread.looper)
            }
        } catch (_: Throwable) {
        }
    }

    fun setHookStatus(name: String, status: String) {
        hookStatuses[name] = status
        writeStatusAsync(0L)
    }

    fun postDelayed(delayMs: Long, block: () -> Unit) {
        val h = handler ?: return
        h.postDelayed({
            try {
                block()
            } catch (_: Throwable) {
            }
        }, delayMs)
    }

    fun writeStatusAsync(policyUpdatedMs: Long) {
        if (policyUpdatedMs > 0L) {
            lastPolicyUpdatedMs = policyUpdatedMs
        }
        val effectivePolicyUpdatedMs = lastPolicyUpdatedMs
        val h = handler ?: return
        h.post {
            try {
                val dir = File(SystemPaths.BASE_DIR)
                if (!dir.exists()) dir.mkdirs()

                val obj = JSONObject()
                obj.put("active", true)
                obj.put("version", BuildConfig.VERSION_NAME)
                obj.put("pid", Process.myPid())
                obj.put("sdkInt", Build.VERSION.SDK_INT)
                obj.put("bootTimeMs", bootTimeMs)
                if (effectivePolicyUpdatedMs > 0L) {
                    obj.put("policyUpdatedMs", effectivePolicyUpdatedMs)
                }
                val hooksObj = JSONObject()
                hookStatuses.forEach { (k, v) -> hooksObj.put(k, v) }
                obj.put("hooks", hooksObj)

                val tmp = File("${SystemPaths.STATUS_FILE}.tmp")
                tmp.writeText(obj.toString())
                tmp.setReadable(true, false)
                tmp.renameTo(File(SystemPaths.STATUS_FILE))
            } catch (_: Throwable) {
            }
        }
    }

    fun record(
        pkg: String,
        op: String,
        action: String,
        detail: String = "",
        isBackground: Boolean = false
    ) {
        try {
            val nowMono = SystemClock.elapsedRealtime()
            val nowWall = System.currentTimeMillis()
            val burstKey = "$pkg|$op|$action|$isBackground"

            val existing = activeBursts[burstKey]
            if (existing != null && nowMono - existing.firstMonoMs < DEDUPE_WINDOW_MS) {
                existing.count.incrementAndGet()
                existing.lastTsMs = nowWall
                scheduleFlush()
                return
            }

            if (existing != null && activeBursts.remove(burstKey, existing)) {
                enqueueBurst(existing)
            }

            val fresh = PendingBurst(
                pkg = pkg,
                op = op,
                action = action,
                detail = detail,
                isBackground = isBackground,
                firstMonoMs = nowMono,
                lastTsMs = nowWall
            )
            val raced = activeBursts.putIfAbsent(burstKey, fresh)
            if (raced != null) {
                raced.count.incrementAndGet()
                raced.lastTsMs = nowWall
            }

            if (activeBursts.size > 600) {
                drainExpiredBursts(nowMono)
            }
            scheduleFlush()
        } catch (_: Throwable) {
        }
    }

    private fun enqueueBurst(burst: PendingBurst) {
        val lineObj = JSONObject()
        lineObj.put("ts", burst.lastTsMs)
        lineObj.put("pkg", burst.pkg)
        lineObj.put("op", burst.op)
        lineObj.put("action", burst.action)
        if (burst.detail.isNotEmpty()) {
            lineObj.put("detail", burst.detail)
        }
        if (burst.isBackground) {
            lineObj.put("bg", true)
        }
        val repeatCount = burst.count.get()
        if (repeatCount > 1) {
            lineObj.put("count", repeatCount)
        }
        queue.add(lineObj.toString())
    }

    private fun drainExpiredBursts(nowMono: Long) {
        val it = activeBursts.entries.iterator()
        while (it.hasNext()) {
            val entry = it.next()
            val burst = entry.value
            if (nowMono - burst.firstMonoMs >= DEDUPE_WINDOW_MS) {
                if (activeBursts.remove(entry.key, burst)) {
                    enqueueBurst(burst)
                }
            }
        }
    }

    private fun scheduleFlush() {
        val h = handler ?: return
        if (flushScheduled.compareAndSet(false, true)) {
            h.postDelayed({
                flushScheduled.set(false)
                flushNow()
            }, FLUSH_DELAY_MS)
        }
    }

    private fun flushNow() {
        try {
            drainExpiredBursts(SystemClock.elapsedRealtime())
            if (queue.isEmpty()) {
                if (activeBursts.isNotEmpty()) {
                    scheduleFlush()
                }
                return
            }
            val sb = StringBuilder()
            var count = 0
            while (count < 400) {
                val item = queue.poll() ?: break
                sb.append(item).append('\n')
                count++
            }
            if (sb.isEmpty()) {
                if (activeBursts.isNotEmpty()) {
                    scheduleFlush()
                }
                return
            }

            val file = File(SystemPaths.EVENTS_FILE)
            file.parentFile?.let { if (!it.exists()) it.mkdirs() }

            FileOutputStream(file, true).use { fos ->
                fos.write(sb.toString().toByteArray(Charsets.UTF_8))
            }
            file.setReadable(true, false)

            if (file.length() > MAX_FILE_BYTES) {
                rotateFile(file)
            }
            if (!queue.isEmpty() || activeBursts.isNotEmpty()) {
                scheduleFlush()
            }
        } catch (_: Throwable) {
        }
    }

    private fun rotateFile(file: File) {
        try {
            val lines = file.readLines()
            val keep = if (lines.size > KEEP_LINES_ON_ROTATE) {
                lines.takeLast(KEEP_LINES_ON_ROTATE)
            } else {
                lines
            }
            val tmp = File("${file.absolutePath}.tmp")
            tmp.writeText(keep.joinToString("\n") + "\n")
            tmp.setReadable(true, false)
            tmp.renameTo(file)
        } catch (_: Throwable) {
        }
    }
}
