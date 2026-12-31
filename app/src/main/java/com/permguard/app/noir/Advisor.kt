package com.permguard.app.noir

import com.permguard.app.model.PermCatalog

object Advisor {

    private val CORE = setOf(
        "com.miui.securitycenter",
        "com.miui.guardprovider",
        "com.xiaomi.xmsf",
        "com.xiaomi.digitalkey",
        "com.android.systemui",
        "com.miui.home",
        "com.android.settings",
        "com.android.phone",
        "com.android.mms",
        "com.android.incallui"
    )

    private fun isCoreProtected(pkg: String): Boolean =
        pkg in CORE || PermCatalog.isFrameworkExcludedFromBulk(pkg)

    fun advise(
        pkg: String,
        isSystem: Boolean,
        category: Category,
        permissions: List<String>,
        dataTypes: List<DataType>,
        trackerHosts: List<String>,
        commandEndpoints: List<String>,
        allEndpoints: List<String>
    ): List<Recommendation> {
        if (pkg == "android") return emptyList()

        val protected = isCoreProtected(pkg)
        val out = ArrayList<Recommendation>()

        if ("FOREGROUND_SERVICE_MEDIA_PROJECTION" in permissions && !protected) {
            out += Recommendation(
                pkg = pkg,
                action = ActionType.APPOP_PROJECT_MEDIA,
                risk = "HIGH",
                reason = "声明常驻录屏/投屏服务权限，建议在 PermGuard 中撤销录屏授权",
                autoSafe = false
            )
        }

        if ("PACKAGE_USAGE_STATS" in permissions && category == Category.TELEMETRY && isSystem && !protected) {
            out += Recommendation(
                pkg = pkg,
                action = ActionType.APPOP_USAGE_STATS,
                risk = "MED",
                reason = "遥测类系统应用可读取应用使用统计（安全可限制）",
                autoSafe = true
            )
        }

        if (trackerHosts.isNotEmpty() && !protected) {
            out += Recommendation(
                pkg = pkg,
                action = ActionType.BLOCK_TRACKER_DOMAINS,
                risk = if (isSystem) "HIGH" else "MED",
                reason = "发现 ${trackerHosts.size} 个追踪/广告域名，可在 LSPosed 联网层安全黑洞拦截（不影响功能域名）",
                autoSafe = true
            )
        }

        val carrierChannel = category == Category.CARRIER ||
            allEndpoints.any { it.startsWith("coap://") || it.startsWith("coaps://") }
        if (carrierChannel) {
            out += Recommendation(
                pkg = pkg,
                action = ActionType.REVIEW,
                risk = "HIGH",
                reason = "运营商/OMA-DM 通道（CoAP 或运营商组件），拦截前需确认是否影响注册、VoLTE 或短信",
                autoSafe = false
            )
        }

        if ((category == Category.TELEMETRY || category == Category.ADS) && !protected) {
            out += Recommendation(
                pkg = pkg,
                action = ActionType.REVIEW,
                risk = if (isSystem) "HIGH" else "MED",
                reason = if (isSystem) {
                    "遥测/广告类系统组件，无法卸载，建议拦截追踪域名并限制 AppOps"
                } else {
                    "遥测/广告密度高，建议开启追踪拦截与指纹伪装"
                },
                autoSafe = false
            )
        }

        if (!isSystem && !protected && DataType.APPS in dataTypes) {
            out += Recommendation(
                pkg = pkg,
                action = ActionType.HIDE_APP_LIST,
                risk = "MED",
                reason = "持有读取应用列表权限，建议通过 LSPosed 返回空白应用列表防画像",
                autoSafe = false
            )
        }

        if (!isSystem && !protected && DataType.IDENTITY in dataTypes) {
            out += Recommendation(
                pkg = pkg,
                action = ActionType.SPOOF_IDENTITY,
                risk = "MED",
                reason = "持有读取设备标识权限，建议返回虚假 Android ID",
                autoSafe = false
            )
        }

        if (!isSystem && !protected &&
            (category == Category.SHOPPING || category == Category.SOCIAL || category == Category.ADS || trackerHosts.size >= 3)
        ) {
            out += Recommendation(
                pkg = pkg,
                action = ActionType.BLOCK_CLIPBOARD,
                risk = "MED",
                reason = "存在高频营销或追踪特征，建议将读取剪贴板设为「仅前台」或「返回空」",
                autoSafe = false
            )
        }

        if (commandEndpoints.isNotEmpty() && category == Category.TELEMETRY && !protected) {
            out += Recommendation(
                pkg = pkg,
                action = ActionType.BLOCK_DNS,
                risk = "HIGH",
                reason = "遥测组件存在下行指令/WebSocket 端点，建议核查并断网或域名拦截",
                autoSafe = false
            )
        }

        return out.distinctBy { it.action }
    }
}
