package com.permguard.app.xposed

/**
 * Pure domain & host+path matcher used both by Xposed hooks and JVM unit tests.
 * Supports:
 * - exact/suffix host rules: "umeng.com" matches "umeng.com" and "alog.umeng.com"
 * - host + path prefix rules: "api.example.com/track" matches host "api.example.com" with path "/track/v2"
 * - explicit allowlist overrides so users can un-block any single host without disabling the rest
 */
object NetworkRuleMatcher {

    fun hostMatches(host: String, ruleHost: String): Boolean {
        val h = host.lowercase().trimEnd('.')
        val r = ruleHost.lowercase().trimEnd('.')
        if (h.isEmpty() || r.isEmpty()) return false
        return h == r || h.endsWith(".$r")
    }

    private fun pathMatches(path: String?, rulePath: String): Boolean {
        if (path == null || rulePath.isEmpty()) return false
        if (path == rulePath) return true
        if (rulePath.endsWith("/")) return path.startsWith(rulePath)
        return path.startsWith("$rulePath/")
    }

    fun findBlockingRule(
        host: String,
        path: String?,
        blockedRules: Set<String>,
        allowedRules: Set<String>
    ): String? {
        val cleanHost = host.lowercase().trimEnd('.')
        if (cleanHost.isEmpty()) return null

        if (allowedRules.any { allowed ->
                val a = allowed.trim().lowercase()
                if (a.isEmpty()) return@any false
                if ('/' in a) {
                    val slash = a.indexOf('/')
                    val aHost = a.substring(0, slash)
                    val aPath = a.substring(slash)
                    hostMatches(cleanHost, aHost) && pathMatches(path, aPath)
                } else {
                    hostMatches(cleanHost, a)
                }
            }
        ) {
            return null
        }

        for (rule in blockedRules) {
            val trimmed = rule.trim().lowercase()
            if (trimmed.isEmpty()) continue
            val slashIdx = trimmed.indexOf('/')
            if (slashIdx > 0) {
                val rHost = trimmed.substring(0, slashIdx)
                val rPath = trimmed.substring(slashIdx)
                if (hostMatches(cleanHost, rHost) && pathMatches(path, rPath)) {
                    return trimmed
                }
            } else {
                if (hostMatches(cleanHost, trimmed)) {
                    return trimmed
                }
            }
        }
        return null
    }

    fun isTrackableHostname(host: String): Boolean {
        val h = host.lowercase().trim()
        if (h.isEmpty() || !h.contains('.')) return false
        if (h == "localhost" || h == "127.0.0.1" || h.startsWith("10.") || h.startsWith("192.168.")) return false
        if (h.all { it.isDigit() || it == '.' || it == ':' }) return false
        return true
    }
}
