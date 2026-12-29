package com.permguard.app.data

import android.content.Context
import com.permguard.app.model.PermConfig
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

@Serializable
data class UndoEntry(
    val id: String,
    val ts: Long,
    val summary: String,
    val pkg: String? = null,
    val previousRulesJson: String
)

/**
 * Persists up to 60 recent configuration snapshots in `undo_history.json` so any permission,
 * template, spoofing, or firewall change can be undone in one tap.
 */
object UndoHistoryStore {

    private const val FILE_NAME = "undo_history.json"
    private const val MAX_ENTRIES = 60

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(context: Context): List<UndoEntry> {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.exists()) return emptyList()
        return runCatching {
            decodeEntries(file.readText(Charsets.UTF_8))
        }.getOrDefault(emptyList())
    }

    fun record(
        context: Context,
        summary: String,
        pkg: String?,
        previousConfig: PermConfig
    ): List<UndoEntry> {
        val existing = load(context)
        val entry = createEntry(summary = summary, pkg = pkg, previousConfig = previousConfig)
        val updated = (listOf(entry) + existing).take(MAX_ENTRIES)
        save(context, updated)
        return updated
    }

    fun remove(context: Context, id: String): List<UndoEntry> {
        val updated = load(context).filterNot { it.id == id }
        save(context, updated)
        return updated
    }

    fun clear(context: Context): List<UndoEntry> {
        save(context, emptyList())
        return emptyList()
    }

    fun decodeRules(entry: UndoEntry): PermConfig? {
        if (entry.previousRulesJson.isBlank()) return null
        return runCatching {
            json.decodeFromString(PermConfig.serializer(), entry.previousRulesJson)
        }.getOrNull()
    }

    internal fun createEntry(
        summary: String,
        pkg: String?,
        previousConfig: PermConfig,
        ts: Long = System.currentTimeMillis()
    ): UndoEntry {
        val shortUid = UUID.randomUUID().toString().substring(0, 8)
        return UndoEntry(
            id = "${ts}_$shortUid",
            ts = ts,
            summary = summary,
            pkg = pkg,
            previousRulesJson = encodeConfig(previousConfig)
        )
    }

    internal fun encodeConfig(config: PermConfig): String =
        json.encodeToString(PermConfig.serializer(), config)

    internal fun encodeEntries(entries: List<UndoEntry>): String =
        json.encodeToString(ListSerializer(UndoEntry.serializer()), entries)

    internal fun decodeEntries(raw: String): List<UndoEntry> {
        if (raw.isBlank()) return emptyList()
        return runCatching {
            json.decodeFromString(ListSerializer(UndoEntry.serializer()), raw)
        }.getOrDefault(emptyList())
    }

    private fun save(context: Context, entries: List<UndoEntry>) {
        runCatching {
            val file = File(context.applicationContext.filesDir, FILE_NAME)
            val tmp = File(context.applicationContext.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(encodeEntries(entries), Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(encodeEntries(entries), Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}
