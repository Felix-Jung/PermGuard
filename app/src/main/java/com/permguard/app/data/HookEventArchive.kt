package com.permguard.app.data

import android.content.Context
import com.permguard.app.model.PermEvent
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Durable local archive for app-process hook events (tracker blackhole / motion sensor)
 * that are only emitted to the volatile logcat ring buffer. Merged on every refresh so
 * entries survive logcat rotation up to the configured retention window (7–30 days).
 */
object HookEventArchive {

    internal const val FILE_NAME = "hook_events_v1.jsonl"
    private const val CLEARED_TS_FILE = "events_cleared_ts.txt"
    private const val MAX_EVENTS = 3000
    private const val DEFAULT_RETENTION_DAYS = 7
    private const val DAY_MS = 24L * 60L * 60L * 1000L

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private fun keyOf(e: PermEvent): String = "${e.ts}|${e.pkg}|${e.op}|${e.action}|${e.detail}"

    fun loadClearedBeforeTs(context: Context): Long = synchronized(lock) {
        runCatching {
            val f = File(context.applicationContext.filesDir, CLEARED_TS_FILE)
            if (!f.isFile) 0L else f.readText(Charsets.UTF_8).trim().toLongOrNull() ?: 0L
        }.getOrDefault(0L)
    }

    fun saveClearedBeforeTs(context: Context, ts: Long) = synchronized(lock) {
        runCatching {
            val dir = context.applicationContext.filesDir
            val target = File(dir, CLEARED_TS_FILE)
            val tmp = File(dir, "$CLEARED_TS_FILE.tmp")
            tmp.writeText(ts.toString(), Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(ts.toString(), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    internal fun mergeEvents(
        existing: List<PermEvent>,
        fresh: List<PermEvent>,
        nowMs: Long,
        cutoffTs: Long,
        retentionDays: Int = DEFAULT_RETENTION_DAYS
    ): List<PermEvent> {
        val maxAgeMs = retentionDays.coerceIn(7, 30).toLong() * DAY_MS
        val merged = LinkedHashMap<String, PermEvent>()
        (existing + fresh).forEach { e ->
            if (e.ts > cutoffTs && nowMs - e.ts <= maxAgeMs) {
                merged[keyOf(e)] = e
            }
        }
        return merged.values.sortedByDescending { it.ts }.take(MAX_EVENTS)
    }

    fun mergeAndPersist(
        context: Context,
        fresh: List<PermEvent>,
        cutoffTs: Long,
        retentionDays: Int = DEFAULT_RETENTION_DAYS
    ): List<PermEvent> = synchronized(lock) {
        val dir = context.applicationContext.filesDir
        val file = File(dir, FILE_NAME)
        val existing = runCatching {
            if (!file.isFile) emptyList() else file.readLines().mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) null else runCatching { json.decodeFromString(PermEvent.serializer(), trimmed) }.getOrNull()
            }
        }.getOrDefault(emptyList())
        val merged = mergeEvents(existing, fresh, System.currentTimeMillis(), cutoffTs, retentionDays)
        if (merged.size != existing.size || fresh.isNotEmpty()) {
            runCatching {
                val payload = merged.joinToString("\n") { json.encodeToString(PermEvent.serializer(), it) }
                val tmp = File(dir, "$FILE_NAME.tmp")
                tmp.writeText(payload, Charsets.UTF_8)
                if (!tmp.renameTo(file)) {
                    file.writeText(payload, Charsets.UTF_8)
                    tmp.delete()
                }
            }
        }
        merged
    }

    fun clear(context: Context) {
        synchronized(lock) {
            val dir = context.applicationContext.filesDir
            runCatching { File(dir, FILE_NAME).delete() }
            runCatching { File(dir, "$FILE_NAME.tmp").delete() }
        }
    }
}
