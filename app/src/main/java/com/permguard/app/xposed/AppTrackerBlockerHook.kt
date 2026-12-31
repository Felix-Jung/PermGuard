package com.permguard.app.xposed

import android.app.AndroidAppHelper
import android.os.SystemClock
import android.provider.Settings
import android.util.Base64
import android.util.Log
import com.permguard.app.data.PolicyStore
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import org.json.JSONObject
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Surgical app-process tracker domain blackhole hook ported from NoirGuard.
 * Only activates for apps explicitly toggled on in PermGuard and checked in LSPosed/Vector scope.
 * Hot-reloads rules from Settings.Global (`permguard_tracker_conf` + `permguard_tracker_ver`).
 */
object AppTrackerBlockerHook {

    private const val LOG_TAG = "PermGuardTracker"
    private const val CACHE_TTL_MS = 2000L
    private const val LOG_THROTTLE_MS = 5000L

    internal data class TrackerPolicy(
        val enabled: Boolean = false,
        val blockedRules: Set<String> = emptySet(),
        val allowedRules: Set<String> = emptySet()
    )

    private val installed = AtomicBoolean(false)
    private val logThrottle = ConcurrentHashMap<String, Long>()

    @Volatile
    private var cachedPolicy: TrackerPolicy = TrackerPolicy()

    @Volatile
    private var cachedVersion: String? = null

    @Volatile
    private var lastFetchMonoMs: Long = 0L

    internal fun parsePolicyForPackage(rawB64: String?, pkg: String): TrackerPolicy {
        if (rawB64.isNullOrBlank() || pkg.isBlank()) return TrackerPolicy()
        return try {
            val jsonText = String(Base64.decode(rawB64, Base64.DEFAULT), Charsets.UTF_8)
            val root = JSONObject(jsonText)
            val obj = root.optJSONObject(pkg) ?: return TrackerPolicy()
            val blocked = LinkedHashSet<String>()
            obj.optJSONArray("b")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim().lowercase()
                    if (v.isNotEmpty()) blocked.add(v)
                }
            }
            val allowed = LinkedHashSet<String>()
            obj.optJSONArray("a")?.let { arr ->
                for (i in 0 until arr.length()) {
                    val v = arr.optString(i).trim().lowercase()
                    if (v.isNotEmpty()) allowed.add(v)
                }
            }
            val enabled = obj.optBoolean("e", false) && blocked.isNotEmpty()
            TrackerPolicy(enabled = enabled, blockedRules = blocked, allowedRules = allowed)
        } catch (_: Throwable) {
            TrackerPolicy()
        }
    }

    fun install(lpparam: XC_LoadPackage.LoadPackageParam) {
        val pkg = lpparam.packageName
        if (pkg.isNullOrBlank()) return
        if (!installed.compareAndSet(false, true)) return

        try {
            // 1. InetAddress DNS lookup
            runCatching {
                val inetCls = XposedHelpers.findClass("java.net.InetAddress", lpparam.classLoader)
                val dnsHook = object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val host = param.args.firstOrNull() as? String ?: return
                        val policy = resolvePolicy(pkg)
                        if (!policy.enabled) return
                        val hit = NetworkRuleMatcher.findBlockingRule(host, null, policy.blockedRules, policy.allowedRules)
                            ?: return
                        logThrottled(pkg, host, hit)
                        param.throwable = UnknownHostException("Blocked by PermGuard: $host")
                    }
                }
                XposedBridge.hookAllMethods(inetCls, "getAllByName", dnsHook)
                XposedBridge.hookAllMethods(inetCls, "getByName", dnsHook)
            }

            // 2. java.net.URL.openConnection (supports host + path)
            runCatching {
                val urlCls = XposedHelpers.findClass("java.net.URL", lpparam.classLoader)
                XposedBridge.hookAllMethods(urlCls, "openConnection", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val url = param.thisObject as? URL ?: return
                        val host = url.host ?: return
                        val path = url.path ?: ""
                        val policy = resolvePolicy(pkg)
                        if (!policy.enabled) return
                        val hit = NetworkRuleMatcher.findBlockingRule(host, path, policy.blockedRules, policy.allowedRules)
                            ?: return
                        val label = if ('/' in hit) "$host$path".take(90) else host
                        logThrottled(pkg, label, hit)
                        param.throwable = IOException("Blocked by PermGuard: $host")
                    }
                })
            }

            // 3. java.net.Socket.connect
            runCatching {
                val socketCls = XposedHelpers.findClass("java.net.Socket", lpparam.classLoader)
                XposedBridge.hookAllMethods(socketCls, "connect", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        val addr = param.args.firstOrNull() as? InetSocketAddress ?: return
                        val host = addr.hostString ?: return
                        val policy = resolvePolicy(pkg)
                        if (!policy.enabled) return
                        val hit = NetworkRuleMatcher.findBlockingRule(host, null, policy.blockedRules, policy.allowedRules)
                            ?: return
                        logThrottled(pkg, host, hit)
                        param.throwable = IOException("Blocked by PermGuard: $host")
                    }
                })
            }

            // 4. OkHttp3 RealCall (supports host + path & clean Callback.onFailure on enqueue)
            for (realCallName in listOf("okhttp3.internal.connection.RealCall", "okhttp3.RealCall")) {
                runCatching {
                    val callCls = XposedHelpers.findClassIfExists(realCallName, lpparam.classLoader) ?: return@runCatching
                    val okHook = object : XC_MethodHook() {
                        override fun beforeHookedMethod(param: MethodHookParam) {
                            val policy = resolvePolicy(pkg)
                            if (!policy.enabled) return
                            val req = runCatching { XposedHelpers.callMethod(param.thisObject, "request") }.getOrNull() ?: return
                            val httpUrl = runCatching { XposedHelpers.callMethod(req, "url") }.getOrNull() ?: return
                            val host = runCatching { XposedHelpers.callMethod(httpUrl, "host") as? String }.getOrNull() ?: return
                            val path = runCatching { XposedHelpers.callMethod(httpUrl, "encodedPath") as? String }.getOrNull() ?: ""
                            val hit = NetworkRuleMatcher.findBlockingRule(host, path, policy.blockedRules, policy.allowedRules)
                                ?: return
                            val label = if ('/' in hit) "$host$path".take(90) else host
                            logThrottled(pkg, label, hit)
                            if (param.method.name == "enqueue") {
                                val callback = param.args.firstOrNull()
                                if (callback != null) {
                                    runCatching {
                                        XposedHelpers.callMethod(
                                            callback,
                                            "onFailure",
                                            param.thisObject,
                                            IOException("Blocked by PermGuard: $host")
                                        )
                                    }
                                }
                                param.result = null
                            } else {
                                param.throwable = IOException("Blocked by PermGuard: $host")
                            }
                        }
                    }
                    XposedBridge.hookAllMethods(callCls, "execute", okHook)
                    XposedBridge.hookAllMethods(callCls, "enqueue", okHook)
                }
            }
        } catch (_: Throwable) {
            installed.set(false)
        }
    }

    private fun resolvePolicy(pkg: String): TrackerPolicy {
        val now = SystemClock.elapsedRealtime()
        if (now - lastFetchMonoMs < CACHE_TTL_MS) {
            return cachedPolicy
        }
        lastFetchMonoMs = now

        val cr = runCatching { AndroidAppHelper.currentApplication()?.contentResolver }.getOrNull()
            ?: return cachedPolicy
        val ver = runCatching { Settings.Global.getString(cr, PolicyStore.TRACKER_GLOBAL_VER_KEY) }.getOrNull()
        if (ver != null && ver == cachedVersion) {
            return cachedPolicy
        }
        val rawB64 = runCatching { Settings.Global.getString(cr, PolicyStore.TRACKER_GLOBAL_KEY) }.getOrNull()
        cachedVersion = ver
        val parsed = parsePolicyForPackage(rawB64, pkg)
        cachedPolicy = parsed
        return parsed
    }

    private fun logThrottled(pkg: String, hostOrPath: String, rule: String) {
        try {
            val nowMono = SystemClock.elapsedRealtime()
            val key = "$pkg|$hostOrPath"
            val last = logThrottle[key]
            if (last != null && nowMono - last < LOG_THROTTLE_MS) return
            logThrottle[key] = nowMono
            if (logThrottle.size > 128) {
                val cutoff = nowMono - LOG_THROTTLE_MS * 2
                logThrottle.entries.removeIf { it.value < cutoff }
            }
            val safeDetail = "$hostOrPath ($rule)".replace('|', '_')
            val ts = System.currentTimeMillis()
            Log.i(LOG_TAG, "$ts|$pkg|TRACKER_BLOCK|DENY|$safeDetail")
        } catch (_: Throwable) {
        }
    }
}
