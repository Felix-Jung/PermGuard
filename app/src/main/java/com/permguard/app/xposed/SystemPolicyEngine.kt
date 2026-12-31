package com.permguard.app.xposed

import android.os.SystemClock
import com.permguard.app.model.PermMode
import com.permguard.app.model.SystemPaths
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.ConcurrentHashMap

/**
 * Lock-free, hot-reloading policy engine inside system_server.
 * Checks policy.json mtime at most once per second (~1 stat syscall) and swaps an immutable snapshot.
 */
object SystemPolicyEngine {

    private const val RELOAD_INTERVAL_MS = 1000L

    // ActivityManager.PROCESS_STATE_TOP = 2, PROCESS_STATE_BOUND_TOP = 3
    private const val FOREGROUND_PROC_STATE_THRESHOLD = 3

    private const val HEX_CHARS = "0123456789abcdef"

    private val STRICT_BG_OPS = setOf(
        "READ_CLIPBOARD",
        "FINE_LOCATION",
        "COARSE_LOCATION",
        "CAMERA",
        "RECORD_AUDIO"
    )

    private val PROTECTED_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.permguard.app",
        "com.android.settings",
        "com.android.phone",
        "com.android.shell",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.inputmethod.latin"
    )

    private val ESSENTIAL_VISIBLE_PACKAGES = setOf(
        "android",
        "com.android.systemui",
        "com.android.webview",
        "com.google.android.webview",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.android.vending",
        "com.google.android.trichromelibrary",
        "com.google.android.ext.services",
        "com.google.android.ext.shared",
        "com.android.packageinstaller",
        "com.google.android.packageinstaller",
        "com.android.externalstorage",
        "com.google.android.tts",
        "com.android.networkstack",
        "com.android.captiveportallogin",
        "com.android.permissioncontroller",
        "com.google.android.permissioncontroller",
        "com.android.providers.media",
        "com.android.providers.media.module",
        "com.android.providers.downloads",
        "com.android.providers.contacts",
        "com.android.providers.settings",
        "com.android.documentsui",
        "com.google.android.documentsui"
    )

    data class PolicySnapshot(
        val updatedMs: Long = 0L,
        val logAll: Boolean = false,
        val autoApplyNewApps: Boolean = false,
        val autoRuleEnabledSinceMs: Long = 0L,
        val autoRules: Map<String, PermMode> = emptyMap(),
        val appRules: Map<String, Map<String, PermMode>> = emptyMap(),
        val strictBackgroundMode: Boolean = false,
        val fakeLocationEnabled: Boolean = false,
        val fakeLatitude: Double = 39.9042,
        val fakeLongitude: Double = 116.4074,
        val fakeLocationPackages: Set<String> = emptySet(),
        val spoofAndroidIdPackages: Set<String> = emptySet(),
        val customAndroidIds: Map<String, String> = emptyMap(),
        val trackerRules: Map<String, TrackerRule> = emptyMap()
    )

    data class TrackerRule(
        val enabled: Boolean,
        val blocked: Set<String>,
        val allowed: Set<String>
    )

    enum class Action {
        NONE,      // No rule matched; let Android handle natively
        ALLOW,     // Explicitly allowed
        IGNORE,    // Silently return empty/null without crashing
        FG_BLOCK,  // Foreground-only rule triggered while app is in background -> return empty/null
        DENY       // Hard deny / error
    }

    data class Decision(
        val action: Action,
        val configuredMode: PermMode,
        val shouldLog: Boolean
    ) {
        val shouldReturnEmpty: Boolean
            get() = action == Action.IGNORE || action == Action.FG_BLOCK
        val isBlocked: Boolean
            get() = action == Action.IGNORE || action == Action.FG_BLOCK || action == Action.DENY
    }

    @Volatile
    private var snapshot = PolicySnapshot()

    @Volatile
    private var lastCheckMonoMs = 0L

    @Volatile
    private var lastFileMtime = -1L

    @Volatile
    private var lastFileSize = -1L

    @Volatile
    private var testingMode = false

    private val uidProcStates = ConcurrentHashMap<Int, Int>()
    private val uidPkgCache = ConcurrentHashMap<Int, String>()

    fun isProtectedPackage(pkg: String?, uid: Int): Boolean {
        if (uid in 0 until 10000) return true
        if (pkg.isNullOrBlank()) return true
        if (pkg in PROTECTED_PACKAGES) return true
        if (pkg.startsWith("com.android.providers.")) return true
        return false
    }

    fun isEssentialVisiblePackage(pkg: String?): Boolean {
        if (pkg.isNullOrBlank()) return false
        if (pkg in ESSENTIAL_VISIBLE_PACKAGES) return true
        if (pkg.startsWith("com.android.providers.")) return true
        if (pkg.startsWith("com.google.android.providers.")) return true
        if (pkg.startsWith("com.google.android.trichromelibrary")) return true
        return false
    }

    fun updateUidProcState(uid: Int, procState: Int) {
        if (uid >= 10000) {
            uidProcStates[uid] = procState
        }
    }

    fun recordUidPackage(uid: Int, pkg: String?) {
        if (uid >= 10000 && !pkg.isNullOrBlank()) {
            uidPkgCache.putIfAbsent(uid, pkg)
        }
    }

    fun getCachedPackage(uid: Int): String? = uidPkgCache[uid]

    fun isUidForeground(uid: Int): Boolean {
        val state = uidProcStates[uid] ?: return true
        return state <= FOREGROUND_PROC_STATE_THRESHOLD
    }

    fun getSnapshot(): PolicySnapshot {
        maybeReload()
        return snapshot
    }

    fun evaluate(
        pkg: String?,
        uid: Int,
        op: String,
        firstInstallTimeMs: Long = 0L
    ): Decision {
        if (isProtectedPackage(pkg, uid)) {
            return Decision(Action.NONE, PermMode.DEFAULT, shouldLog = false)
        }
        val safePkg = pkg!!
        val snap = getSnapshot()

        val pkgMap = snap.appRules[safePkg]
        val configuredMode = when {
            pkgMap != null && pkgMap.containsKey(op) -> pkgMap[op] ?: PermMode.DEFAULT
            pkgMap == null && snap.autoApplyNewApps && snap.autoRuleEnabledSinceMs > 0L &&
                firstInstallTimeMs >= snap.autoRuleEnabledSinceMs -> {
                snap.autoRules[op] ?: PermMode.DEFAULT
            }
            else -> PermMode.DEFAULT
        }

        return when (configuredMode) {
            PermMode.DEFAULT -> {
                if (snap.strictBackgroundMode && op in STRICT_BG_OPS && !isUidForeground(uid)) {
                    Decision(Action.FG_BLOCK, PermMode.DEFAULT, shouldLog = true)
                } else {
                    Decision(Action.NONE, PermMode.DEFAULT, shouldLog = snap.logAll)
                }
            }
            PermMode.ALLOW -> Decision(Action.ALLOW, PermMode.ALLOW, shouldLog = snap.logAll)
            PermMode.IGNORE -> Decision(Action.IGNORE, PermMode.IGNORE, shouldLog = true)
            PermMode.DENY -> Decision(Action.DENY, PermMode.DENY, shouldLog = true)
            PermMode.FOREGROUND -> {
                if (isUidForeground(uid)) {
                    Decision(Action.ALLOW, PermMode.FOREGROUND, shouldLog = snap.logAll)
                } else {
                    Decision(Action.FG_BLOCK, PermMode.FOREGROUND, shouldLog = true)
                }
            }
        }
    }

    fun shouldSpoofLocation(pkg: String?, uid: Int, blockedDecision: Decision? = null): Boolean {
        if (isProtectedPackage(pkg, uid)) return false
        if (blockedDecision != null && blockedDecision.action == Action.DENY) return false
        val safePkg = pkg!!
        val snap = getSnapshot()
        if (safePkg in snap.fakeLocationPackages) return true
        return snap.fakeLocationEnabled
    }

    fun isGlobalFakeLocationEnabled(): Boolean = getSnapshot().fakeLocationEnabled

    fun shouldSpoofAndroidId(pkg: String?, uid: Int): Boolean {
        if (isProtectedPackage(pkg, uid)) return false
        val safePkg = pkg!!
        return safePkg in getSnapshot().spoofAndroidIdPackages
    }

    /**
     * Builds the per-app hook config (motion sensor + tracker blackhole) for the calling app only.
     * Returns null when the app has no rules so the response is indistinguishable from stock
     * SettingsProvider behaviour for unknown call() methods.
     */
    fun hookConfFor(pkg: String?, uid: Int): AppHookConf? {
        if (isProtectedPackage(pkg, uid)) return null
        val safePkg = pkg!!
        val snap = getSnapshot()
        val motion = snap.appRules[safePkg]?.get("MOTION_SENSORS") ?: PermMode.DEFAULT
        val tracker = snap.trackerRules[safePkg]
        if (motion == PermMode.DEFAULT && tracker == null) return null
        return AppHookConf(
            version = snap.updatedMs,
            motionMode = motion,
            trackerEnabled = tracker?.enabled == true,
            trackerBlocked = tracker?.blocked.orEmpty(),
            trackerAllowed = tracker?.allowed.orEmpty()
        )
    }

    private val secureRandom: SecureRandom by lazy { SecureRandom() }

    fun isValidAndroidId(id: String): Boolean =
        id.length == 16 && id.all { it in '0'..'9' || it in 'a'..'f' || it in 'A'..'F' }

    /**
     * Always computes the deterministic 16-hex-char Android ID derived from SHA-256("permguard:" + pkg).
     */
    fun defaultFakeAndroidId(pkg: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
            .digest("permguard:$pkg".toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(16)
        for (i in 0 until 8) {
            val b = digest[i].toInt() and 0xFF
            sb.append(HEX_CHARS[b ushr 4])
            sb.append(HEX_CHARS[b and 0x0F])
        }
        return sb.toString()
    }

    /**
     * Generates a cryptographically random 16-hex-char Android ID.
     */
    fun randomAndroidId(): String {
        val bytes = ByteArray(8)
        secureRandom.nextBytes(bytes)
        val sb = StringBuilder(16)
        for (i in 0 until 8) {
            val b = bytes[i].toInt() and 0xFF
            sb.append(HEX_CHARS[b ushr 4])
            sb.append(HEX_CHARS[b and 0x0F])
        }
        return sb.toString()
    }

    /**
     * Returns custom 16-hex Android ID override for [pkg] if configured and valid,
     * otherwise falls back to [defaultFakeAndroidId].
     */
    fun generateFakeAndroidId(pkg: String): String {
        val custom = getSnapshot().customAndroidIds[pkg]?.trim()
        if (!custom.isNullOrEmpty() && isValidAndroidId(custom)) {
            return custom.lowercase()
        }
        return defaultFakeAndroidId(pkg)
    }

    fun setSnapshotForTesting(testSnapshot: PolicySnapshot) {
        testingMode = true
        snapshot = testSnapshot
    }

    fun resetForTesting() {
        testingMode = false
        snapshot = PolicySnapshot()
        lastCheckMonoMs = 0L
        lastFileMtime = -1L
        lastFileSize = -1L
        uidProcStates.clear()
        uidPkgCache.clear()
    }

    fun forceReload() {
        testingMode = false
        lastCheckMonoMs = 0L
        lastFileMtime = -1L
        lastFileSize = -1L
        maybeReload()
    }

    private fun monotonicNowMs(): Long {
        return try {
            SystemClock.elapsedRealtime()
        } catch (_: Throwable) {
            System.nanoTime() / 1_000_000L
        }
    }

    private fun parseStringSet(arr: JSONArray?): Set<String> {
        if (arr == null || arr.length() == 0) return emptySet()
        val result = HashSet<String>(arr.length())
        for (i in 0 until arr.length()) {
            val item = arr.optString(i, "").trim()
            if (item.isNotEmpty()) {
                result.add(item)
            }
        }
        return result
    }

    private fun maybeReload() {
        if (testingMode) return
        val now = monotonicNowMs()
        if (now - lastCheckMonoMs < RELOAD_INTERVAL_MS) return
        lastCheckMonoMs = now

        try {
            val file = File(SystemPaths.POLICY_FILE)
            if (!file.exists()) return
            val mtime = file.lastModified()
            val size = file.length()
            if (mtime == lastFileMtime && size == lastFileSize && mtime > 0L) return

            val text = file.readText()
            if (text.isBlank()) return
            val root = JSONObject(text)

            val updatedMs = root.optLong("updatedMs", mtime)
            val logAll = root.optBoolean("logAll", false)
            val autoApply = root.optBoolean("autoApplyNewApps", false)
            val autoSince = root.optLong("autoRuleEnabledSinceMs", 0L)
            val strictBg = root.optBoolean("strictBackgroundMode", false)
            val fakeLocEnabled = root.optBoolean("fakeLocationEnabled", false)
            val fakeLat = root.optDouble("fakeLatitude", 39.9042).takeIf { it.isFinite() } ?: 39.9042
            val fakeLng = root.optDouble("fakeLongitude", 116.4074).takeIf { it.isFinite() } ?: 116.4074
            val fakeLocPkgs = parseStringSet(root.optJSONArray("fakeLocationPackages"))
            val spoofIdPkgs = parseStringSet(root.optJSONArray("spoofAndroidIdPackages"))
            val customIds = HashMap<String, String>()
            root.optJSONObject("customAndroidIds")?.let { customObj ->
                val keys = customObj.keys()
                while (keys.hasNext()) {
                    val pkg = keys.next().trim()
                    val id = customObj.optString(pkg, "").trim()
                    if (pkg.isNotEmpty() && isValidAndroidId(id)) {
                        customIds[pkg] = id.lowercase()
                    }
                }
            }

            val autoRules = HashMap<String, PermMode>()
            root.optJSONObject("autoRules")?.let { autoObj ->
                val keys = autoObj.keys()
                while (keys.hasNext()) {
                    val op = keys.next()
                    val mode = PermMode.fromWire(autoObj.optString(op))
                    if (mode != PermMode.DEFAULT) autoRules[op] = mode
                }
            }

            val appRules = HashMap<String, Map<String, PermMode>>()
            root.optJSONObject("apps")?.let { appsObj ->
                val pkgs = appsObj.keys()
                while (pkgs.hasNext()) {
                    val pkg = pkgs.next()
                    val opObj = appsObj.optJSONObject(pkg) ?: continue
                    val rules = HashMap<String, PermMode>()
                    val ops = opObj.keys()
                    while (ops.hasNext()) {
                        val op = ops.next()
                        val mode = PermMode.fromWire(opObj.optString(op))
                        if (mode != PermMode.DEFAULT) rules[op] = mode
                    }
                    if (rules.isNotEmpty()) {
                        appRules[pkg] = rules
                    }
                }
            }

            val trackerRules = HashMap<String, TrackerRule>()
            root.optJSONObject("trackerRules")?.let { trObj ->
                val trPkgs = trObj.keys()
                while (trPkgs.hasNext()) {
                    val pkg = trPkgs.next().trim()
                    val ruleObj = trObj.optJSONObject(pkg) ?: continue
                    val blocked = parseStringSet(ruleObj.optJSONArray("b")).mapTo(HashSet()) { it.lowercase() }
                    val allowed = parseStringSet(ruleObj.optJSONArray("a")).mapTo(HashSet()) { it.lowercase() }
                    if (pkg.isNotEmpty() && (blocked.isNotEmpty() || allowed.isNotEmpty())) {
                        trackerRules[pkg] = TrackerRule(
                            enabled = ruleObj.optBoolean("e", false) && blocked.isNotEmpty(),
                            blocked = blocked,
                            allowed = allowed
                        )
                    }
                }
            }

            snapshot = PolicySnapshot(
                updatedMs = updatedMs,
                logAll = logAll,
                autoApplyNewApps = autoApply,
                autoRuleEnabledSinceMs = autoSince,
                autoRules = autoRules,
                appRules = appRules,
                strictBackgroundMode = strictBg,
                fakeLocationEnabled = fakeLocEnabled,
                fakeLatitude = fakeLat,
                fakeLongitude = fakeLng,
                fakeLocationPackages = fakeLocPkgs,
                spoofAndroidIdPackages = spoofIdPkgs,
                customAndroidIds = customIds,
                trackerRules = trackerRules
            )
            lastFileMtime = mtime
            lastFileSize = size
            SystemEventLogger.writeStatusAsync(updatedMs)
        } catch (_: Throwable) {
        }
    }
}
