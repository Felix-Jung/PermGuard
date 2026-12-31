package com.permguard.app.noir

import android.content.Context
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persists the last full-device NOIR scan so results survive app restarts and enable
 * incremental rescans (only new/updated packages are re-parsed).
 */
object NoirScanStore {

    private const val FILE_NAME = "noir_scan_v1.json"

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(context: Context): ScanSummary? = runCatching {
        val file = File(context.filesDir, FILE_NAME)
        if (!file.isFile) return@runCatching null
        json.decodeFromString(ScanSummary.serializer(), file.readText())
    }.getOrNull()

    fun save(context: Context, summary: ScanSummary) {
        runCatching {
            val target = File(context.filesDir, FILE_NAME)
            val tmp = File(context.filesDir, "$FILE_NAME.tmp")
            tmp.writeText(json.encodeToString(ScanSummary.serializer(), summary))
            if (!tmp.renameTo(target)) {
                target.writeText(tmp.readText())
                tmp.delete()
            }
        }
    }

    fun clear(context: Context) {
        runCatching { File(context.filesDir, FILE_NAME).delete() }
    }

    /** Merges a freshly scanned single app into an existing summary (null if no summary yet). */
    fun upsert(summary: ScanSummary?, audit: AppAuditResult): ScanSummary? {
        if (summary == null) return null
        val sorted = (summary.apps.filterNot { it.pkg == audit.pkg } + audit).sortedWith(
            compareByDescending<AppAuditResult> { it.score }
                .thenByDescending { it.trackerHosts.size }
                .thenBy { it.pkg }
        )
        return summary.copy(
            candidatePackages = maxOf(summary.candidatePackages, sorted.size),
            highRiskCount = sorted.count { it.score >= RiskThresholds.HIGH_RISK_SCORE },
            uniqueTrackerDomains = sorted.flatMap { it.trackerHosts }.toSortedSet().toList(),
            apps = sorted
        )
    }
}
