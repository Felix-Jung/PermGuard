package com.permguard.app.root

import android.content.Context
import com.permguard.app.data.HookEventArchive
import com.permguard.app.model.PermEvent
import com.permguard.app.model.SystemHookStatus
import com.permguard.app.model.SystemPaths
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject

/**
 * Reads live system_server hook status and permission access/intercept logs from /data/system/permguard/.
 * Gracefully degrades to inactive/empty when running on non-Root (Shizuku / Basic) backends.
 */
object SystemBridgeReader {

    @Volatile
    private var clearedBeforeTs: Long = 0L

    suspend fun readHookStatus(): SystemHookStatus {
        if (PrivilegedShell.resolveActiveBackend() != ActiveBackend.ROOT) {
            return SystemHookStatus(active = false)
        }
        val res = RootShell.execRootOnly("cat ${SystemPaths.STATUS_FILE} 2>/dev/null", timeoutSec = 5)
        if (!res.isSuccess || res.stdout.isBlank()) return SystemHookStatus(active = false)
        return try {
            val obj = JSONObject(res.stdout)
            val hooks = LinkedHashMap<String, String>()
            obj.optJSONObject("hooks")?.let { h ->
                val keys = h.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    hooks[k] = h.optString(k, "")
                }
            }
            SystemHookStatus(
                active = obj.optBoolean("active", false),
                version = obj.optString("version", ""),
                pid = obj.optInt("pid", 0),
                sdkInt = obj.optInt("sdkInt", 0),
                bootTimeMs = obj.optLong("bootTimeMs", 0L),
                policyUpdatedMs = obj.optLong("policyUpdatedMs", 0L),
                hooks = hooks
            )
        } catch (_: Throwable) {
            SystemHookStatus(active = false)
        }
    }

    suspend fun readRecentEvents(
        limit: Int = 400,
        context: Context? = null,
        retentionDays: Int = 30
    ): List<PermEvent> {
        val backend = PrivilegedShell.resolveActiveBackend()
        if (backend == ActiveBackend.NONE) return emptyList()

        val list = ArrayList<PermEvent>()
        val persistedCutoff = if (context != null) {
            withContext(Dispatchers.IO) { HookEventArchive.loadClearedBeforeTs(context) }
        } else {
            0L
        }
        val cutoff = maxOf(clearedBeforeTs, persistedCutoff)
        if (cutoff > clearedBeforeTs) clearedBeforeTs = cutoff

        if (backend == ActiveBackend.ROOT) {
            val res = RootShell.execRootOnly(
                "tail -n $limit ${SystemPaths.EVENTS_FILE} 2>/dev/null",
                timeoutSec = 8
            )
            if (res.isSuccess && res.stdout.isNotBlank()) {
                res.stdout.lineSequence().forEach { raw ->
                    val line = raw.trim()
                    if (!line.startsWith("{")) return@forEach
                    try {
                        val obj = JSONObject(line)
                        val ts = obj.optLong("ts", 0L)
                        if (ts <= cutoff) return@forEach
                        list.add(
                            PermEvent(
                                ts = ts,
                                pkg = obj.optString("pkg", ""),
                                op = obj.optString("op", ""),
                                action = obj.optString("action", ""),
                                detail = obj.optString("detail", ""),
                                isBackground = obj.optBoolean("bg", false),
                                count = obj.optInt("count", 1).coerceAtLeast(1)
                            )
                        )
                    } catch (_: Throwable) {
                    }
                }
            }
        }

        // Also merge surgical AppMotionSensorHook & AppTrackerBlockerHook events emitted via logcat
        val logcatRes = PrivilegedShell.exec(
            "logcat -d -v raw -s PermGuardSensor:I PermGuardTracker:I 2>/dev/null | tail -n $limit",
            timeoutSec = 6
        )
        val hookEvents = ArrayList<PermEvent>()
        if (logcatRes.isSuccess && logcatRes.stdout.isNotBlank()) {
            logcatRes.stdout.lineSequence().forEach { raw ->
                val trimmed = raw.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("----")) return@forEach
                val payload = trimmed
                    .substringAfter("PermGuardSensor: ", trimmed)
                    .substringAfter("PermGuardTracker: ")
                    .trim()
                val parts = payload.split('|', limit = 5)
                if (parts.size < 4) return@forEach
                val ts = parts[0].trim().toLongOrNull() ?: return@forEach
                if (ts <= cutoff) return@forEach
                val pkg = parts[1].trim()
                val op = parts[2].trim()
                val action = parts[3].trim()
                val detail = parts.getOrNull(4)?.trim().orEmpty()
                if (pkg.isNotEmpty() && op.isNotEmpty() && action.isNotEmpty()) {
                    hookEvents.add(
                        PermEvent(
                            ts = ts,
                            pkg = pkg,
                            op = op,
                            action = action,
                            detail = detail,
                            isBackground = action == "FG_BLOCK",
                            count = 1
                        )
                    )
                }
            }
        }

        // Persist app-process hook events beyond the volatile logcat ring buffer
        if (context != null) {
            val archived = withContext(Dispatchers.IO) {
                HookEventArchive.mergeAndPersist(context, hookEvents, cutoff, retentionDays)
            }
            list.addAll(archived)
        } else {
            list.addAll(hookEvents)
        }

        return list
            .sortedByDescending { it.ts }
            .take(limit)
    }

    suspend fun clearEvents(context: Context? = null): Boolean {
        val now = System.currentTimeMillis()
        clearedBeforeTs = now
        if (context != null) {
            withContext(Dispatchers.IO) {
                HookEventArchive.saveClearedBeforeTs(context, now)
                HookEventArchive.clear(context)
            }
        }
        if (PrivilegedShell.resolveActiveBackend() != ActiveBackend.ROOT) {
            return true
        }
        val res = RootShell.execRootOnly(
            ": > ${SystemPaths.EVENTS_FILE} 2>/dev/null || rm -f ${SystemPaths.EVENTS_FILE}",
            timeoutSec = 5
        )
        return res.isSuccess
    }
}
