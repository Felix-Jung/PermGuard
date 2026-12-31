package com.permguard.app.data

import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermEvent

data class ParsedTrackerDetail(
    val host: String,
    val rule: String?
)

data class TrackerHostRank(
    val host: String,
    val count: Int,
    val appCount: Int
)

data class TrackerLogSummary(
    val totalBlocked: Int = 0,
    val affectedApps: Int = 0,
    val topHosts: List<TrackerHostRank> = emptyList()
)

object TrackerAnalytics {

    private val RULE_SUFFIX_REGEX = Regex("""^(.+?)\s*\(([^()]+)\)$""")

    /**
     * Parses `AppTrackerBlockerHook` event detail such as `"alog.umeng.com (umeng.com)"`
     * or `"api.example.com/track/v2 (api.example.com/track)"`.
     */
    fun parseDetail(rawDetail: String): ParsedTrackerDetail {
        val trimmed = rawDetail.trim()
        if (trimmed.isEmpty()) return ParsedTrackerDetail(host = "", rule = null)
        val match = RULE_SUFFIX_REGEX.matchEntire(trimmed)
        if (match != null) {
            val target = match.groupValues[1].trim().lowercase()
            val rule = match.groupValues[2].trim().lowercase().takeIf { it.isNotEmpty() }
            return ParsedTrackerDetail(host = target, rule = rule)
        }
        return ParsedTrackerDetail(host = trimmed.lowercase(), rule = null)
    }

    /** Strips any `/path` suffix so allowlist / copy targets a clean hostname when desired. */
    fun hostOnly(target: String): String = target.trim().lowercase().substringBefore('/')

    fun summarize(
        events: List<PermEvent>,
        range: StatsRange,
        nowMs: Long = System.currentTimeMillis()
    ): TrackerLogSummary {
        val windowMs = when (range) {
            StatsRange.TODAY_24H -> 24L * 60L * 60L * 1000L
            StatsRange.DAYS_7 -> 7L * 24L * 60L * 60L * 1000L
            StatsRange.DAYS_30 -> 30L * 24L * 60L * 60L * 1000L
        }
        val minTs = nowMs - windowMs
        var total = 0
        val globalApps = HashSet<String>()
        val hostCounts = HashMap<String, Int>()
        val hostApps = HashMap<String, MutableSet<String>>()

        events.forEach { ev ->
            if (ev.ts < minTs) return@forEach
            if (PermCatalog.normalizeOpName(ev.op) != "TRACKER_BLOCK") return@forEach
            val c = ev.count.coerceAtLeast(1)
            total += c
            if (ev.pkg.isNotBlank()) globalApps.add(ev.pkg)
            val parsed = parseDetail(ev.detail)
            val host = hostOnly(parsed.host).ifBlank { parsed.rule.orEmpty() }
            if (host.isNotEmpty()) {
                hostCounts[host] = (hostCounts[host] ?: 0) + c
                if (ev.pkg.isNotBlank()) {
                    hostApps.getOrPut(host) { HashSet() }.add(ev.pkg)
                }
            }
        }

        val topHosts = hostCounts.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(5)
            .map { (host, count) ->
                TrackerHostRank(
                    host = host,
                    count = count,
                    appCount = hostApps[host]?.size ?: 0
                )
            }

        return TrackerLogSummary(
            totalBlocked = total,
            affectedApps = globalApps.size,
            topHosts = topHosts
        )
    }
}
