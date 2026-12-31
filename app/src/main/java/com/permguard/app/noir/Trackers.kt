package com.permguard.app.noir

object Trackers {

    private val DOMAINS: List<Pair<String, String>> = listOf(
        "umeng.com" to "Umeng",
        "appsflyer.com" to "AppsFlyer",
        "adjust.com" to "Adjust",
        "facebook.com" to "Meta",
        "facebook.net" to "Meta",
        "firebase" to "Firebase",
        "crashlytics" to "Firebase",
        "bytedance" to "ByteDance",
        "zijieapi" to "ByteDance",
        "pangle" to "ByteDance",
        "qq.com" to "Tencent",
        "tencent" to "Tencent",
        "amap.com" to "Alibaba",
        "aliyun" to "Alibaba",
        "alibaba" to "Alibaba",
        "baidu.com" to "Baidu",
        "sogou.com" to "Sogou",
        "iflytek" to "iFlytek",
        "voicecloud" to "iFlytek",
        "sentry.io" to "Sentry",
        "mixpanel" to "Mixpanel",
        "amplitude.com" to "Amplitude",
        "onesignal.com" to "OneSignal",
        "bugly.qq.com" to "Bugly",
        "growingio.com" to "GrowingIO",
        "sensorsdata" to "Sensors",
        "getui" to "Getui",
        "jpush" to "JPush",
        "xmpush" to "MiPush",
        "umengcloud" to "Umeng"
    )

    val DEX_SIGNATURES: List<Pair<String, String>> = listOf(
        "Lcom/umeng/" to "Umeng",
        "Lcom/appsflyer/" to "AppsFlyer",
        "Lcom/adjust/" to "Adjust",
        "Lcom/facebook/" to "Meta",
        "Lcom/google/firebase/" to "Firebase",
        "Lcom/bytedance/" to "ByteDance",
        "Lcom/tencent/bugly/" to "Bugly",
        "Lcom/tencent/stat/" to "Tencent",
        "Lcom/alibaba/" to "Alibaba",
        "Lcom/baidu/mobstat/" to "Baidu",
        "Lcom/sogou/" to "Sogou",
        "Lcom/iflytek/" to "iFlytek",
        "Lio/sentry/" to "Sentry",
        "Lcom/mixpanel/" to "Mixpanel",
        "Lcom/amplitude/" to "Amplitude",
        "Lcom/onesignal/" to "OneSignal",
        "Lcom/igexin/" to "Getui",
        "Lcn/jpush/" to "JPush",
        "Lcom/growingio/" to "GrowingIO",
        "Lcom/sensorsdata/" to "Sensors",
        "Lcom/xiaomi/push/" to "MiPush"
    )

    fun fromEndpoints(urls: List<String>): Set<String> {
        val hosts = urls.mapNotNull { Exposure.hostOf(it) }
        return DOMAINS.filter { (token, _) ->
            hosts.any { host ->
                host == token ||
                    host.endsWith(".$token") ||
                    host.split('.').any { label ->
                        label == token || label.startsWith("$token-") || label.startsWith("$token.")
                    }
            }
        }.map { it.second }.toSortedSet()
    }
}
