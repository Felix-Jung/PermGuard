package com.permguard.app.model

import kotlinx.serialization.Serializable

object SystemPaths {
    const val BASE_DIR = "/data/system/permguard"
    const val POLICY_FILE = "$BASE_DIR/policy.json"
    const val STATUS_FILE = "$BASE_DIR/status.json"
    const val EVENTS_FILE = "$BASE_DIR/events.jsonl"
}

@Serializable
enum class PermMode(
    val wire: String,
    val label: String,
    val shortLabel: String,
    val description: String
) {
    DEFAULT("default", "默认", "默认", "跟随系统原策略"),
    ALLOW("allow", "允许", "允许", "放行系统层检查（不自动替未授权权限点同意）"),
    FOREGROUND("foreground", "仅前台", "前台", "仅前台可用；未授权时仍会弹窗询问，同意后切后台自动拦截"),
    IGNORE("ignore", "返回空", "空数据", "静默返回空数据；未授权时仍会弹窗，同意后自动返回空防泄露"),
    DENY("deny", "拒绝", "拒绝", "彻底拒绝并撤销系统运行时授权");

    val isRestricted: Boolean
        get() = this == FOREGROUND || this == IGNORE || this == DENY

    companion object {
        fun fromWire(value: String?): PermMode {
            return when (value?.trim()?.lowercase()) {
                "allow" -> ALLOW
                "foreground" -> FOREGROUND
                "ignore" -> IGNORE
                "deny", "errored" -> DENY
                else -> DEFAULT
            }
        }
    }
}

enum class PermCategory(val label: String) {
    PRIVACY("隐私数据"),
    LOCATION_SENSOR("定位传感"),
    MEDIA_STORAGE("影音存储"),
    BEHAVIOR("行为系统")
}

data class PermSpec(
    val op: String,
    val label: String,
    val description: String,
    val category: PermCategory,
    val isRuntimePermission: Boolean = false,
    val androidPermission: String? = null,
    val isVirtualHookOnly: Boolean = false,
    val supportsEmptyReturn: Boolean = true,
    val nativeAppOpAliases: List<String> = emptyList(),
    val riskWeight: Int = 1 // 1..3 for privacy risk scoring
) {
    fun isDeclaredIn(perms: Set<String>): Boolean {
        if (perms.isEmpty()) return false
        if (androidPermission != null && androidPermission in perms) return true
        return when (op) {
            "GET_INSTALLED_APPS" -> {
                "android.permission.QUERY_ALL_PACKAGES" in perms ||
                    "com.android.permission.GET_INSTALLED_APPS" in perms ||
                    "android.permission.GET_INSTALLED_APPS" in perms
            }
            "GET_USAGE_STATS" -> "android.permission.PACKAGE_USAGE_STATS" in perms
            "MONITOR_LOCATION" -> "android.permission.ACCESS_BACKGROUND_LOCATION" in perms
            "MANAGE_EXTERNAL_STORAGE" -> "android.permission.MANAGE_EXTERNAL_STORAGE" in perms
            "SYSTEM_ALERT_WINDOW" -> "android.permission.SYSTEM_ALERT_WINDOW" in perms
            "REQUEST_INSTALL_PACKAGES" -> "android.permission.REQUEST_INSTALL_PACKAGES" in perms
            "WRITE_SETTINGS" -> "android.permission.WRITE_SETTINGS" in perms
            else -> false
        }
    }
}

@Serializable
data class PermTemplate(
    val id: String,
    val name: String,
    val description: String,
    val builtIn: Boolean = false,
    val rules: Map<String, PermMode> = emptyMap()
)

@Serializable
data class PermConfig(
    val version: Int = 1,
    val logAllAccess: Boolean = false,
    val autoApplyNewApps: Boolean = false,
    val autoTemplateId: String = "tpl_privacy_balanced",
    val autoRuleEnabledSinceMs: Long = 0L,
    val appRules: Map<String, Map<String, PermMode>> = emptyMap(),
    val customTemplates: List<PermTemplate> = emptyList(),
    val strictBackgroundMode: Boolean = false, // auto-block clipboard/location/camera/mic in background for 3rd-party apps unless ALLOW
    val fakeLocationEnabled: Boolean = false,
    val fakeLatitude: Double = 39.9042,
    val fakeLongitude: Double = 116.4074,
    val fakeLocationName: String = "",
    val fakeLocationPackages: Set<String> = emptySet(),
    val spoofAndroidIdPackages: Set<String> = emptySet(),
    val customAndroidIds: Map<String, String> = emptyMap(),
    val motionSensorPrecisionOnly: Boolean = false,
    val themeMode: String = "system", // "system" | "light" | "dark"
    val privilegeMode: String = "auto", // "auto" | "root" | "shizuku" | "basic"
    val blockedWifiPackages: Set<String> = emptySet(),
    val blockedMobilePackages: Set<String> = emptySet(),
    val appLockEnabled: Boolean = false,
    val whitelistPackages: Set<String> = emptySet(),
    val statsRetentionDays: Int = 30, // 7 | 14 | 30
    val autoCheckUpdate: Boolean = true,
    val lastUpdateCheckMs: Long = 0L,
    val ignoredUpdateTag: String = "",
    val trackerBlockEnabledPackages: Set<String> = emptySet(),
    val trackerBlockedDomains: Map<String, Set<String>> = emptyMap(),
    val trackerAllowedDomains: Map<String, Set<String>> = emptyMap()
) {
    fun isWifiBlocked(pkg: String): Boolean = pkg in blockedWifiPackages
    fun isMobileBlocked(pkg: String): Boolean = pkg in blockedMobilePackages
}

@Serializable
data class PermEvent(
    val ts: Long,
    val pkg: String,
    val op: String,
    val action: String, // ALLOW, IGNORE, FG_BLOCK, DENY, FAKE
    val detail: String = "",
    val isBackground: Boolean = false,
    val count: Int = 1
) {
    val isBlocked: Boolean
        get() = action == "IGNORE" || action == "FG_BLOCK" || action == "DENY"

    val isFaked: Boolean
        get() = action == "FAKE"
}

@Serializable
data class SystemHookStatus(
    val active: Boolean = false,
    val version: String = "",
    val pid: Int = 0,
    val sdkInt: Int = 0,
    val bootTimeMs: Long = 0L,
    val policyUpdatedMs: Long = 0L,
    val hooks: Map<String, String> = emptyMap()
)

data class InstalledAppInfo(
    val pkg: String,
    val label: String,
    val uid: Int,
    val isSystem: Boolean,
    val versionName: String,
    val firstInstallTime: Long,
    val declaredPermissions: Set<String> = emptySet(),
    val isDisabled: Boolean = false,
    val lastUpdateTime: Long = 0L
)

data class AppMetaInfo(
    val targetSdk: Int = 0,
    val minSdk: Int = 0,
    val apkSizeBytes: Long = 0L,
    val lastUpdateTime: Long = 0L,
    val signingSha256: String = "",
    val isDebuggable: Boolean = false,
    val activityCount: Int = 0,
    val serviceCount: Int = 0,
    val receiverCount: Int = 0,
    val providerCount: Int = 0
)

data class AppPermState(
    val spec: PermSpec,
    val configuredMode: PermMode,
    val systemMode: PermMode,
    val rawSystemMode: String,
    val isDeclaredByApp: Boolean = false,
    val runtimeGranted: Boolean? = null
)
