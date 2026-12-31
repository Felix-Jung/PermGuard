package com.permguard.app.data

import android.content.Context
import com.permguard.app.model.PermEvent
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Durable local archive for app-process hook events (tracker blackhole / motion sensor)
 * that are only emitted to the volatile logcat ring buffer. Merged on every refresh so
 * entries survive logcat rotation for up to 7 days.
 */
object HookEventArchive {

    private const val FILE_NAME = "hook_events_v1.jsonl"
    private const val MAX_EVENTS = 3000
    private const val MAX_AGE_MS = 7L * 24L * 60L * 60L * 1000L

    private val json = Json { ignoreUnknownKeys = true }
    private val lock = Any()

    private fun keyOf(e: PermEvent): String = "${e.ts}|${e.pkg}|${e.op}|${e.action}|${e.detail}"

    internal fun mergeEvents(
        existing: List<PermEvent>,
        fresh: List<PermEvent>,
        nowMs: Long,
        cutoffTs: Long
    ): List<PermEvent> {
        val merged = LinkedHashMap<String, PermEvent>()
        (existing + fresh).forEach { e ->
            if (e.ts > cutoffTs && nowMs - e.ts <= MAX_AGE_MS) {
                merged[keyOf(e)] = e
            }
        }
        return merged.values.sortedByDescending { it.ts }.take(MAX_EVENTS)
    }

    fun mergeAndPersist(context: Context, fresh: List<PermEvent>, cutoffTs: Long): List<PermEvent> = synchronized(lock) {
        val file = File(context.filesDir, FILE_NAME)
        val existing = runCatching {
            if (!file.isFile) emptyList() else file.readLines().mapNotNull { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty()) null else runCatching { json.decodeFromString(PermEvent.serializer(), trimmed) }.getOrNull()
            }
        }.getOrDefault(emptyList())
        val merged = mergeEvents(existing, fresh, System.currentTimeMillis(), cutoffTs)
        if (merged.size != existing.size || fresh.isNotEmpty()) {
            runCatching {
                val tmp = File(context.filesDir, "$FILE_NAME.tmp")
                tmp.writeText(merged.joinToString("\n") { json.encodeToString(PermEvent.serializer(), it) })
                if (!tmp.renameTo(file)) {
                    file.writeText(tmp.readText())
                    tmp.delete()
                }
            }
        }
        merged
    }

    fun clear(context: Context) {
        synchronized(lock) {
            runCatching { File(context.filesDir, FILE_NAME).delete() }
        }
    }
}
