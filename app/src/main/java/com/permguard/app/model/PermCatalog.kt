package com.permguard.app.model

object PermCatalog {

    val ALL_SPECS: List<PermSpec> = listOf(
        // 1. 隐私数据
        PermSpec(
            op = "GET_INSTALLED_APPS",
            label = "读取应用列表",
            description = "系统框架层过滤已安装列表，仅返回自身与必要系统组件，零崩溃",
            category = PermCategory.PRIVACY,
            isVirtualHookOnly = true,
            supportsEmptyReturn = true,
            nativeAppOpAliases = listOf("GET_INSTALLED_APPS", "10022"),
            riskWeight = 3
        ),
        PermSpec(
            op = "READ_CLIPBOARD",
            label = "读取剪贴板",
            description = "防止偷读口令、验证码与复制文本；支持仅前台放行或返回空",
            category = PermCategory.PRIVACY,
            supportsEmptyReturn = true,
            nativeAppOpAliases = listOf("READ_CLIPBOARD"),
            riskWeight = 3
        ),
        PermSpec(
            op = "WRITE_CLIPBOARD",
            label = "写入剪贴板",
            description = "阻止应用静默向剪贴板塞入推广口令",
            category = PermCategory.PRIVACY,
            supportsEmptyReturn = true,
            riskWeight = 2
        ),
        PermSpec(
            op = "READ_CONTACTS",
            label = "读取通讯录",
            description = "设为返回空时保留前台授权态但返回空结果，避免弹窗死循环",
            category = PermCategory.PRIVACY,
            isRuntimePermission = true,
            androidPermission = "android.permission.READ_CONTACTS",
            riskWeight = 3
        ),
        PermSpec(
            op = "WRITE_CONTACTS",
            label = "修改通讯录",
            description = "禁止写入或篡改通讯录条目",
            category = PermCategory.PRIVACY,
            isRuntimePermission = true,
            androidPermission = "android.permission.WRITE_CONTACTS",
            riskWeight = 2
        ),
        PermSpec(
            op = "READ_CALL_LOG",
            label = "读取通话记录",
            description = "静默拦截通话历史读取",
            category = PermCategory.PRIVACY,
            isRuntimePermission = true,
            androidPermission = "android.permission.READ_CALL_LOG",
            riskWeight = 3
        ),
        PermSpec(
            op = "READ_SMS",
            label = "读取短信",
            description = "静默拦截短信收件箱内容读取",
            category = PermCategory.PRIVACY,
            isRuntimePermission = true,
            androidPermission = "android.permission.READ_SMS",
            riskWeight = 3
        ),
        PermSpec(
            op = "RECEIVE_SMS",
            label = "监听新短信",
            description = "阻止在后台监听新到达的短信与验证码",
            category = PermCategory.PRIVACY,
            isRuntimePermission = true,
            androidPermission = "android.permission.RECEIVE_SMS",
            riskWeight = 3
        ),
        PermSpec(
            op = "READ_CALENDAR",
            label = "读取日历",
            description = "拦截读取日程安排与提醒事项",
            category = PermCategory.PRIVACY,
            isRuntimePermission = true,
            androidPermission = "android.permission.READ_CALENDAR",
            riskWeight = 2
        ),
        PermSpec(
            op = "READ_PHONE_STATE",
            label = "读取设备与通话状态",
            description = "拦截读取运营商、手机号、SIM 与设备标识信息",
            category = PermCategory.PRIVACY,
            isRuntimePermission = true,
            androidPermission = "android.permission.READ_PHONE_STATE",
            riskWeight = 3
        ),
        PermSpec(
            op = "GET_USAGE_STATS",
            label = "读取应用使用情况",
            description = "禁止静默统计你的应用打开频率与前台停留时长",
            category = PermCategory.PRIVACY,
            riskWeight = 2
        ),

        // 2. 定位与传感
        PermSpec(
            op = "MOTION_SENSORS",
            label = "重力与运动传感器",
            description = "拦截重力、加速度、陀螺仪与旋转矢量（防摇一摇跳转广告）；支持系统静音或精细过滤",
            category = PermCategory.LOCATION_SENSOR,
            isRuntimePermission = false,
            isVirtualHookOnly = true,
            supportsEmptyReturn = true,
            riskWeight = 2
        ),
        PermSpec(
            op = "FINE_LOCATION",
            label = "精确定位 (GPS)",
            description = "精确位置访问；支持仅前台或静默返回空位置防闪退",
            category = PermCategory.LOCATION_SENSOR,
            isRuntimePermission = true,
            androidPermission = "android.permission.ACCESS_FINE_LOCATION",
            riskWeight = 3
        ),
        PermSpec(
            op = "COARSE_LOCATION",
            label = "粗略定位 (网络)",
            description = "基站/Wi-Fi 大致位置访问",
            category = PermCategory.LOCATION_SENSOR,
            isRuntimePermission = true,
            androidPermission = "android.permission.ACCESS_COARSE_LOCATION",
            riskWeight = 2
        ),
        PermSpec(
            op = "MONITOR_LOCATION",
            label = "后台持续定位",
            description = "拦截后台静默持续定位上报",
            category = PermCategory.LOCATION_SENSOR,
            riskWeight = 3
        ),
        PermSpec(
            op = "BLUETOOTH_SCAN",
            label = "蓝牙扫描",
            description = "防止通过周围蓝牙设备进行侧信道追踪定位",
            category = PermCategory.LOCATION_SENSOR,
            isRuntimePermission = true,
            androidPermission = "android.permission.BLUETOOTH_SCAN",
            riskWeight = 2
        ),
        PermSpec(
            op = "BODY_SENSORS",
            label = "身体传感器",
            description = "拦截心率等生物体征传感器访问",
            category = PermCategory.LOCATION_SENSOR,
            isRuntimePermission = true,
            androidPermission = "android.permission.BODY_SENSORS",
            riskWeight = 2
        ),
        PermSpec(
            op = "ACTIVITY_RECOGNITION",
            label = "健身运动识别",
            description = "防止后台采集步数与出行姿态特征",
            category = PermCategory.LOCATION_SENSOR,
            isRuntimePermission = true,
            androidPermission = "android.permission.ACTIVITY_RECOGNITION",
            riskWeight = 1
        ),

        // 3. 影音与存储
        PermSpec(
            op = "CAMERA",
            label = "调用相机",
            description = "相机拍摄权限，建议限制为仅前台或返回空",
            category = PermCategory.MEDIA_STORAGE,
            isRuntimePermission = true,
            androidPermission = "android.permission.CAMERA",
            riskWeight = 3
        ),
        PermSpec(
            op = "RECORD_AUDIO",
            label = "麦克风录音",
            description = "防止静默开启麦克风监听环境声音",
            category = PermCategory.MEDIA_STORAGE,
            isRuntimePermission = true,
            androidPermission = "android.permission.RECORD_AUDIO",
            riskWeight = 3
        ),
        PermSpec(
            op = "READ_MEDIA_IMAGES",
            label = "读取相册图片",
            description = "Android 13+ 图片库访问，返回空时不触发崩溃",
            category = PermCategory.MEDIA_STORAGE,
            isRuntimePermission = true,
            androidPermission = "android.permission.READ_MEDIA_IMAGES",
            riskWeight = 2
        ),
        PermSpec(
            op = "READ_MEDIA_VIDEO",
            label = "读取视频文件",
            description = "Android 13+ 本地视频库访问",
            category = PermCategory.MEDIA_STORAGE,
            isRuntimePermission = true,
            androidPermission = "android.permission.READ_MEDIA_VIDEO",
            riskWeight = 2
        ),
        PermSpec(
            op = "READ_MEDIA_AUDIO",
            label = "读取音频文件",
            description = "Android 13+ 本地音乐与录音文件访问",
            category = PermCategory.MEDIA_STORAGE,
            isRuntimePermission = true,
            androidPermission = "android.permission.READ_MEDIA_AUDIO",
            riskWeight = 1
        ),
        PermSpec(
            op = "READ_EXTERNAL_STORAGE",
            label = "读取外部存储",
            description = "兼容旧版外部存储读取权限",
            category = PermCategory.MEDIA_STORAGE,
            isRuntimePermission = true,
            androidPermission = "android.permission.READ_EXTERNAL_STORAGE",
            riskWeight = 2
        ),
        PermSpec(
            op = "MANAGE_EXTERNAL_STORAGE",
            label = "所有文件访问权限",
            description = "控制完整磁盘目录扫描能力",
            category = PermCategory.MEDIA_STORAGE,
            riskWeight = 3
        ),

        // 4. 系统与行为
        PermSpec(
            op = "POST_NOTIFICATION",
            label = "发送通知",
            description = "屏蔽应用推送通知",
            category = PermCategory.BEHAVIOR,
            isRuntimePermission = true,
            androidPermission = "android.permission.POST_NOTIFICATIONS",
            riskWeight = 1
        ),
        PermSpec(
            op = "SYSTEM_ALERT_WINDOW",
            label = "悬浮窗显示",
            description = "禁止在其它应用上方弹出悬浮窗或广告遮罩",
            category = PermCategory.BEHAVIOR,
            riskWeight = 2
        ),
        PermSpec(
            op = "REQUEST_INSTALL_PACKAGES",
            label = "安装未知应用",
            description = "阻止诱导或静默拉起 APK 安装器",
            category = PermCategory.BEHAVIOR,
            riskWeight = 2
        ),
        PermSpec(
            op = "RUN_ANY_IN_BACKGROUND",
            label = "后台任意运行",
            description = "限制应用后台常驻保活与数据上报",
            category = PermCategory.BEHAVIOR,
            riskWeight = 2
        ),
        PermSpec(
            op = "PROJECT_MEDIA",
            label = "录屏与投屏",
            description = "禁止捕获屏幕内容",
            category = PermCategory.BEHAVIOR,
            riskWeight = 3
        ),
        PermSpec(
            op = "WRITE_SETTINGS",
            label = "修改系统设置",
            description = "阻止擅自更改亮度、音量、超时等系统设置",
            category = PermCategory.BEHAVIOR,
            riskWeight = 1
        )
    )

    val BY_OP: Map<String, PermSpec> = ALL_SPECS.associateBy { it.op }

    val MONITORED_OPS: Set<String> = ALL_SPECS.map { it.op }.toSet()

    val BUILT_IN_TEMPLATES: List<PermTemplate> = listOf(
        PermTemplate(
            id = "tpl_privacy_balanced",
            name = "隐私收敛（推荐）",
            description = "应用列表/使用统计返回空；剪贴板、定位、相机、麦克风仅前台放行，兼顾日常可用与隐私",
            builtIn = true,
            rules = mapOf(
                "GET_INSTALLED_APPS" to PermMode.IGNORE,
                "READ_CLIPBOARD" to PermMode.FOREGROUND,
                "GET_USAGE_STATS" to PermMode.IGNORE,
                "FINE_LOCATION" to PermMode.FOREGROUND,
                "COARSE_LOCATION" to PermMode.FOREGROUND,
                "MONITOR_LOCATION" to PermMode.IGNORE,
                "CAMERA" to PermMode.FOREGROUND,
                "RECORD_AUDIO" to PermMode.FOREGROUND,
                "ACTIVITY_RECOGNITION" to PermMode.IGNORE
            )
        ),
        PermTemplate(
            id = "tpl_strict_isolation",
            name = "严格隔离（高频敏感）",
            description = "应用列表、剪贴板、通讯录、短信、通话记录、日历、悬浮窗、安装器与后台运行一律静默返回空",
            builtIn = true,
            rules = mapOf(
                "GET_INSTALLED_APPS" to PermMode.IGNORE,
                "MOTION_SENSORS" to PermMode.IGNORE,
                "READ_CLIPBOARD" to PermMode.IGNORE,
                "WRITE_CLIPBOARD" to PermMode.IGNORE,
                "READ_CONTACTS" to PermMode.IGNORE,
                "READ_CALL_LOG" to PermMode.IGNORE,
                "READ_SMS" to PermMode.IGNORE,
                "RECEIVE_SMS" to PermMode.IGNORE,
                "READ_CALENDAR" to PermMode.IGNORE,
                "READ_PHONE_STATE" to PermMode.IGNORE,
                "GET_USAGE_STATS" to PermMode.IGNORE,
                "FINE_LOCATION" to PermMode.FOREGROUND,
                "COARSE_LOCATION" to PermMode.FOREGROUND,
                "MONITOR_LOCATION" to PermMode.IGNORE,
                "BLUETOOTH_SCAN" to PermMode.IGNORE,
                "ACTIVITY_RECOGNITION" to PermMode.IGNORE,
                "CAMERA" to PermMode.FOREGROUND,
                "RECORD_AUDIO" to PermMode.FOREGROUND,
                "SYSTEM_ALERT_WINDOW" to PermMode.IGNORE,
                "REQUEST_INSTALL_PACKAGES" to PermMode.IGNORE,
                "RUN_ANY_IN_BACKGROUND" to PermMode.IGNORE
            )
        ),
        PermTemplate(
            id = "tpl_foreground_only",
            name = "仅前台敏感权限",
            description = "仅收紧剪贴板、定位、相机与麦克风为前台可用，不触碰存储和社交权限",
            builtIn = true,
            rules = mapOf(
                "READ_CLIPBOARD" to PermMode.FOREGROUND,
                "FINE_LOCATION" to PermMode.FOREGROUND,
                "COARSE_LOCATION" to PermMode.FOREGROUND,
                "CAMERA" to PermMode.FOREGROUND,
                "RECORD_AUDIO" to PermMode.FOREGROUND
            )
        ),
        PermTemplate(
            id = "tpl_anti_shake",
            name = "防摇一摇专项",
            description = "专为开屏摇一摇广告设计：禁用重力/加速度/陀螺仪传感器、隐藏应用列表并限制后台读剪贴板",
            builtIn = true,
            rules = mapOf(
                "MOTION_SENSORS" to PermMode.IGNORE,
                "GET_INSTALLED_APPS" to PermMode.IGNORE,
                "READ_CLIPBOARD" to PermMode.FOREGROUND
            )
        )
    )

    /**
     * Normalizes Android op names like "android:fine_location", "OP_READ_CLIPBOARD",
     * or "read_clipboard" into our canonical uppercase op key (e.g. "READ_CLIPBOARD").
     */
    fun normalizeOpName(raw: String?): String {
        if (raw.isNullOrBlank()) return ""
        val stripped = raw.trim()
            .substringAfter(':')
            .removePrefix("OP_")
            .removePrefix("OPSTR_")
            .uppercase()
        return when (stripped) {
            "ACCESS_FINE_LOCATION", "GPS", "FINE_LOCATION_SOURCE" -> "FINE_LOCATION"
            "ACCESS_COARSE_LOCATION", "COARSE_LOCATION_SOURCE" -> "COARSE_LOCATION"
            "POST_NOTIFICATIONS" -> "POST_NOTIFICATION"
            "MONITOR_HIGH_POWER_LOCATION" -> "MONITOR_LOCATION"
            "READ_MEDIA_VISUAL_USER_SELECTED" -> "READ_MEDIA_IMAGES"
            "CAMERA_SANDBOXED" -> "CAMERA"
            "RECORD_AUDIO_SANDBOXED" -> "RECORD_AUDIO"
            else -> stripped
        }
    }

    fun labelForOp(op: String): String {
        val norm = normalizeOpName(op)
        if (norm == "ANDROID_ID") return "设备 Android ID"
        if (norm == "TRACKER_BLOCK") return "拦截追踪域名"
        return BY_OP[norm]?.label ?: norm
    }

    private val FRAMEWORK_BULK_EXCLUDED_PACKAGES: Set<String> = setOf(
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.vending",
        "com.google.android.tts",
        "com.google.android.webview",
        "com.android.webview",
        "com.google.android.packageinstaller",
        "com.android.packageinstaller",
        "com.google.android.projection.gearhead",
        "com.google.android.setupwizard",
        "com.google.android.configupdater",
        "com.google.android.partnersetup",
        "com.google.android.onetimeinitializer",
        "com.google.android.carriersetup",
        "com.google.android.feedback",
        "com.google.android.networkstack",
        "com.google.android.captiveportallogin",
        "com.android.externalstorage",
        "com.google.android.gms.location.history",
        "com.android.systemui",
        "android",
        "com.permguard.app"
    )

    private val FRAMEWORK_BULK_EXCLUDED_PREFIXES: List<String> = listOf(
        "com.google.android.trichromelibrary",
        "com.google.android.ext.",
        "com.google.android.providers.",
        "com.android.providers."
    )

    /**
     * Single-source exclusion list for Google framework & core system components so one-tap
     * bulk hardening, template bulk selection, and auto-new-app rules never break GMS/Play Store.
     */
    fun isFrameworkExcludedFromBulk(pkg: String): Boolean {
        if (pkg.isBlank()) return true
        if (pkg in FRAMEWORK_BULK_EXCLUDED_PACKAGES) return true
        return FRAMEWORK_BULK_EXCLUDED_PREFIXES.any { pkg.startsWith(it) }
    }
}
