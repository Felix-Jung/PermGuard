package com.permguard.app.noir

import kotlinx.serialization.Serializable

/** What kind of user data a permission can expose, matching NOIR's 12 data categories. */
@Serializable
enum class DataType(val label: String) {
    LOCATION("位置"),
    CONTACTS("通讯录"),
    SMS("短信"),
    CALLS("通话记录"),
    MIC("麦克风"),
    CAMERA("相机"),
    SCREEN("屏幕"),
    APPS("应用列表"),
    IDENTITY("设备标识"),
    FILES("文件/相册"),
    CALENDAR("日历"),
    ACCOUNTS("账号")
}

@Serializable
enum class Category(val label: String) {
    TELEMETRY("遥测/统计"),
    ADS("广告"),
    SECURITY("安全/杀毒"),
    AI_VOICE("AI/语音"),
    LOCATION("定位/地图"),
    PUSH("推送"),
    APP_STORE("应用商店"),
    INPUT_METHOD("输入法"),
    PAYMENT("支付"),
    FINANCE("金融"),
    SHOPPING("购物"),
    MEDIA("影音"),
    SOCIAL("社交"),
    GAME("游戏"),
    TOOL("工具"),
    CARRIER("运营商"),
    SYSTEM("系统"),
    OTHER("其他")
}

@Serializable
enum class DomainClass(val label: String) {
    /** Analytics / ads / crash reporting — safe to block for privacy. */
    TRACKER("追踪/广告 (安全可拦截)"),
    /** Unknown purpose — the user should decide. */
    REVIEW("待复核域名"),
    /** Push, login, updates, payments, store, cloud sync — blocking breaks features. */
    FUNCTIONAL("功能域名 (建议放行)")
}

@Serializable
enum class ActionType(val label: String) {
    APPOP_PROJECT_MEDIA("撤销常驻录屏授权"),
    APPOP_USAGE_STATS("禁止读取使用统计"),
    BLOCK_TRACKER_DOMAINS("拦截 NOIR 追踪域名"),
    SPOOF_IDENTITY("伪装设备标识"),
    HIDE_APP_LIST("隐藏已安装应用列表"),
    BLOCK_CLIPBOARD("禁止后台读取剪贴板"),
    REVIEW("人工复核"),
    BLOCK_DNS("DNS / 联网拦截")
}

@Serializable
data class Recommendation(
    val pkg: String,
    val action: ActionType,
    val risk: String,
    val reason: String,
    val autoSafe: Boolean
)

@Serializable
data class ClassifiedHost(
    val host: String,
    val domainClass: DomainClass
)

/** Single source of truth for risk score thresholds across scanner, filters, and UI badges. */
object RiskThresholds {
    const val HIGH_RISK_SCORE = 15
    const val MEDIUM_RISK_SCORE = 9
}

@Serializable
data class AppAuditResult(
    val pkg: String,
    val appName: String,
    val uid: Int,
    val isSystem: Boolean,
    val debuggable: Boolean,
    val versionName: String,
    val versionCode: Long,
    val sharedUid: String?,
    val permissions: List<String>,
    val grantedPermissions: List<String>,
    val dataTypes: List<DataType>,
    val trackerHosts: List<String>,
    val reviewHosts: List<String>,
    val functionalHosts: List<String>,
    val commandEndpoints: List<String>,
    val trackerSdks: List<String>,
    val category: Category,
    val vendor: String?,
    val score: Int,
    val scoreReasons: Map<String, Int>,
    val recommendations: List<Recommendation>,
    val endpointsTruncated: Boolean = false,
    val lastUpdateTime: Long = 0L
) {
    val allUploadHosts: List<String>
        get() = (trackerHosts + reviewHosts + functionalHosts).distinct().sorted()
}

@Serializable
data class ScanDiffSummary(
    val prevScannedAtMillis: Long,
    val newHighRiskApps: List<String> = emptyList(),
    val newTrackerDomains: List<String> = emptyList(),
    val removedTrackerDomains: List<String> = emptyList(),
    val newTrackerSdks: List<String> = emptyList()
) {
    val hasAnyChange: Boolean
        get() = newHighRiskApps.isNotEmpty() ||
            newTrackerDomains.isNotEmpty() ||
            removedTrackerDomains.isNotEmpty() ||
            newTrackerSdks.isNotEmpty()
}

@Serializable
data class ScanHistoryEntry(
    val scannedAtMillis: Long,
    val candidatePackages: Int,
    val highRiskCount: Int,
    val trackerDomainCount: Int,
    val trackerSdkCount: Int,
    val newDomainsCount: Int = 0
)

@Serializable
data class ScanSummary(
    val scannedAtMillis: Long,
    val totalPackagesOnDevice: Int,
    val candidatePackages: Int,
    val highRiskCount: Int,
    val uniqueTrackerDomains: List<String>,
    val apps: List<AppAuditResult>,
    val reusedCount: Int = 0,
    val lastDiff: ScanDiffSummary? = null,
    val history: List<ScanHistoryEntry> = emptyList()
)
