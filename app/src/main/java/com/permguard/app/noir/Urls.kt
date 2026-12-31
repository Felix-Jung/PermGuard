package com.permguard.app.noir

/**
 * Drops strings that look like URLs but cannot be a real endpoint.
 */
object Urls {

    private val PLACEHOLDER = Regex("%(?:\\d+\\$)?[sdif]")
    private val HOST = Regex("^[a-z0-9][a-z0-9.-]*[a-z0-9]$")

    private val HTML_LABELS = setOf(
        "css", "jpg", "jpeg", "png", "gif", "svg", "js", "html", "htm",
        "text-decoration", "font-weight", "background", "margin", "padding",
        "display", "position", "border", "width", "height", "hortcut",
        "interpretation", "language", "recent", "world", "years"
    )

    private fun privateIpv4(host: String): Boolean = when {
        host.startsWith("10.") -> true
        host.startsWith("192.168.") -> true
        host.startsWith("169.254.") -> true
        host.startsWith("172.") -> {
            val second = host.removePrefix("172.").substringBefore('.').toIntOrNull() ?: return false
            second in 16..31
        }
        else -> false
    }

    fun isNoise(url: String): Boolean {
        val lower = url.lowercase()
        if (lower.contains("localhost") || lower.contains("127.0.0.1") || lower.contains("[::1]")) return true
        if (PLACEHOLDER.containsMatchIn(url)) return true
        if (lower.indexOf("http://", 1) >= 0 || lower.indexOf("https://", 1) >= 0) return true
        if (url.any { it == ' ' || it == '<' || it == '>' || it == '"' || it == '\'' }) return true

        val host = Exposure.hostOf(url) ?: return true
        if (Domains.isIgnored(host) || Domains.isTestHost(host)) return true
        if (privateIpv4(host)) return true
        if (host == "0.0.0.0") return true
        if (host.endsWith(".local") || host.endsWith(".lan") || host.endsWith(".internal")) return true
        if (!HOST.matches(host)) return true
        if (!host.contains('.')) return true
        val labels = host.split('.')
        if (labels.last().length < 2) return true
        if (labels.any { it in HTML_LABELS }) return true
        return false
    }

    fun sanitize(urls: List<String>): List<String> =
        urls.filterNot(::isNoise).distinct()
}
