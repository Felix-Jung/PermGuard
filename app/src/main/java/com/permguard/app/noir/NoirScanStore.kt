package com.permguard.app.noir

import android.content.Context
import kotlinx.serialization.json.Json
import java.io.File

/**
 * Persists the last full-device NOIR scan so results survive app restarts and enable
 * incremental rescans (only new/updated packages are re-parsed).
 */
object NoirScanStore {

    internal const val FILE_NAME = "noir_scan_v1.json"
    private const val MAX_HISTORY = 10

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun load(context: Context): ScanSummary? = runCatching {
        val file = File(context.applicationContext.filesDir, FILE_NAME)
        if (!file.isFile) return@runCatching null
        json.decodeFromString(ScanSummary.serializer(), file.readText(Charsets.UTF_8))
    }.getOrNull()

    fun save(context: Context, summary: ScanSummary) {
        runCatching {
            val dir = context.applicationContext.filesDir
            val target = File(dir, FILE_NAME)
            val tmp = File(dir, "$FILE_NAME.tmp")
            val encoded = json.encodeToString(ScanSummary.serializer(), summary)
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(target)) {
                target.writeText(encoded, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }

    fun clear(context: Context) {
        val dir = context.applicationContext.filesDir
        runCatching { File(dir, FILE_NAME).delete() }
        runCatching { File(dir, "$FILE_NAME.tmp").delete() }
    }

    /**
     * Merges a freshly scanned single app into an existing summary, or creates a minimal
     * persisted summary if no full-device scan has been run yet.
     */
    fun upsert(summary: ScanSummary?, audit: AppAuditResult): ScanSummary? {
        if (summary == null) {
            return ScanSummary(
                scannedAtMillis = System.currentTimeMillis(),
                totalPackagesOnDevice = 1,
                candidatePackages = 1,
                highRiskCount = if (audit.score >= RiskThresholds.HIGH_RISK_SCORE) 1 else 0,
                uniqueTrackerDomains = audit.trackerHosts.distinct().sorted(),
                apps = listOf(audit)
            )
        }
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

    /**
     * Computes deltas against the previous global scan and appends a compact history entry
     * (retaining the latest 10 scans).
     */
    fun finalizeWithHistory(previous: ScanSummary?, current: ScanSummary): ScanSummary {
        val diff = if (previous != null) {
            val prevHigh = previous.apps.filter { it.score >= RiskThresholds.HIGH_RISK_SCORE }.mapTo(HashSet()) { it.pkg }
            val currHigh = current.apps.filter { it.score >= RiskThresholds.HIGH_RISK_SCORE }
            val newHighNames = currHigh.filterNot { it.pkg in prevHigh }.map { it.appName }.sorted()

            val prevDomains = previous.uniqueTrackerDomains.toSet()
            val currDomains = current.uniqueTrackerDomains.toSet()
            val newDomains = (currDomains - prevDomains).sorted()
            val removedDomains = (prevDomains - currDomains).sorted()

            val prevSdks = previous.apps.flatMapTo(HashSet()) { it.trackerSdks }
            val currSdks = current.apps.flatMapTo(HashSet()) { it.trackerSdks }
            val newSdks = (currSdks - prevSdks).sorted()

            ScanDiffSummary(
                prevScannedAtMillis = previous.scannedAtMillis,
                newHighRiskApps = newHighNames,
                newTrackerDomains = newDomains,
                removedTrackerDomains = removedDomains,
                newTrackerSdks = newSdks
            )
        } else {
            null
        }

        val uniqueSdkCount = current.apps.flatMapTo(HashSet()) { it.trackerSdks }.size
        val entry = ScanHistoryEntry(
            scannedAtMillis = current.scannedAtMillis,
            candidatePackages = current.candidatePackages,
            highRiskCount = current.highRiskCount,
            trackerDomainCount = current.uniqueTrackerDomains.size,
            trackerSdkCount = uniqueSdkCount,
            newDomainsCount = diff?.newTrackerDomains?.size ?: 0
        )
        val mergedHistory = (listOf(entry) + previous?.history.orEmpty()).take(MAX_HISTORY)
        return current.copy(
            lastDiff = diff,
            history = mergedHistory
        )
    }
}
