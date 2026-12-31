package com.permguard.app.noir

/**
 * Splits discovered hosts into TRACKER (safe to block), FUNCTIONAL (keep), and REVIEW.
 * Faithfully mirrors Verlintas/NOIR Domains classification.
 */
object Domains {

    private val IGNORED_HOSTS = setOf(
        "schemas.android.com",
        "www.w3.org",
        "w3.org",
        "xmlpull.org",
        "jakarta.apache.org",
        "apache.org",
        "ns.adobe.com",
        "xml.apache.org",
        "java.sun.com",
        "www.bea.com",
        "github.com",
        "githubusercontent.com",
        "codeberg.org",
        "schemas.microsoft.com",
        "schemas.xmlsoap.org",
        "openxmlformats.org",
        "openoffice.org",
        "oasis-open.org",
        "openmobilealliance.org",
        "example.org",
        "example.net",
        "developer.mozilla.org",
        "developer.android.com",
        "issuetracker.google.com",
        "youtrack.jetbrains.com",
        "eclipse.org",
        "kotlinlang.org",
        "gradle.org",
        "slf4j.org",
        "json-schema.org",
        "spring.io",
        "reactjs.org",
        "vuejs.org",
        "nodejs.org",
        "npmjs.com",
        "bintray.com",
        "purl.org",
        "iptc.org",
        "npes.org",
        "ccil.org",
        "schema.org",
        "xmlns.com",
        "jetbrains.com",
        "oracle.com",
        "startssl.com",
        "wosign.com",
        "digicert.com",
        "globalsign.com",
        "sectigo.com",
        "letsencrypt.org",
        "verisign.com",
        "symantec.com",
        "localhost"
    )

    private val IPV4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")
    private val IPV6 = Regex("^[0-9a-fA-F:]+$")

    private val FUNCTIONAL_LABELS = setOf(
        "push", "xmpush", "mipush", "fcm", "gcm", "mtalk", "firebase", "jpush", "getui", "google",
        "account", "accounts", "login", "passport", "oauth", "sso", "signin",
        "update", "updater", "ota", "download", "dl",
        "pay", "mipay", "alipay", "unionpay", "wallet",
        "play", "vending", "market", "appstore",
        "cloud", "micloud", "icloud", "backup", "sync",
        "connect"
    )

    private val FUNCTIONAL_DOMAINS = listOf(
        "google.com", "googleapis.com", "gstatic.com"
    )

    private val FUNCTIONAL_SUBSTRINGS = listOf(
        "googleapis", "gstatic", "oppomobile", "heytapmobi"
    )

    private val PUSH_LABELS = setOf(
        "push", "xmpush", "mipush", "fcm", "gcm", "mtalk",
        "umengcloud", "tpns", "getui", "jpush", "firebase"
    )

    private val BLOCK_EXACT = setOf(
        "log", "logs", "ads", "ad", "mon", "px", "ut", "mam", "up4"
    )

    private val BLOCK_SUBSTRINGS = listOf(
        "applog", "errlog", "errnewlog", "rtlog", "rtapplog", "uplog", "apmlog", "aegis-log",
        "monitor", "beacon", "track", "collect", "crash", "metrics",
        "telemetry", "umeng", "appsflyer", "adjust", "oceanengine", "zijieapi", "qplus",
        "snssdk", "cnzz", "growingio", "sensorsdata", "mixpanel", "amplitude", "pangle",
        "sigmob", "adashx", "pingma", "talkingdata", "bugtrace", "huatuo", "apmplus",
        "coverage", "zxid", "oaid", "wkanx", "videoreport",
        "doubleclick", "googlesyndication", "googleadservices", "adservice", "adsystem",
        "app-measurement"
    )

    private val BLOCK_CONTAINS = listOf("report", "analytics")

    private val TEST_LABELS = setOf(
        "test", "testing", "staging", "stg", "dev", "daily", "preview", "sandbox"
    )

    fun classify(host: String): DomainClass {
        val lower = host.lowercase().trimEnd('.')
        val labels = lower.split('.')
        if (labels.any { it in TEST_LABELS }) return DomainClass.REVIEW

        // Explicit tracker/ad/crash/analytics indicators take precedence over broad push vendor labels
        // (e.g. crashlytics.firebase.com, analytics.firebase.com, log.umengcloud.com, ad.getui.com),
        // while keeping pure push hosts like msg.umengcloud.com / fcm.googleapis.com FUNCTIONAL.
        if (labels.any { it in BLOCK_EXACT }) return DomainClass.TRACKER
        if (labels.any { label ->
                BLOCK_SUBSTRINGS.any { token ->
                    if (token == "umeng" && label == "umengcloud") false else label.startsWith(token)
                } || BLOCK_CONTAINS.any { label.contains(it) }
            }
        ) return DomainClass.TRACKER

        if (labels.any { it == "stat" || it == "stats" || it.startsWith("statistic") }) {
            return DomainClass.TRACKER
        }

        if (labels.any { it in PUSH_LABELS }) return DomainClass.FUNCTIONAL
        if (labels.any { it in FUNCTIONAL_LABELS }) return DomainClass.FUNCTIONAL
        if (FUNCTIONAL_DOMAINS.any { lower == it || lower.endsWith(".$it") }) return DomainClass.FUNCTIONAL
        if (labels.any { label -> FUNCTIONAL_SUBSTRINGS.any { label.contains(it) } }) return DomainClass.FUNCTIONAL

        return DomainClass.REVIEW
    }

    fun isTestHost(host: String): Boolean =
        host.lowercase().split('.').any { it in TEST_LABELS }

    fun isIgnored(host: String): Boolean {
        val lower = host.lowercase()
        if (IGNORED_HOSTS.any { lower == it || lower.endsWith(".$it") }) return true
        if (IPV4.matches(lower)) return true
        if (lower.contains(':') && IPV6.matches(lower)) return true
        return false
    }
}
