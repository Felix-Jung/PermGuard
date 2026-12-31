package com.permguard.app.xposed

import android.os.SystemClock
import android.util.Log
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.io.IOException
import java.net.InetSocketAddress
import java.net.URL
import java.net.UnknownHostException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Surgical app-process tracker domain blackhole hook ported from NoirGuard.
 * Only activates for apps explicitly toggled on in PermGuard and checked in LSPosed/Vector scope.
 * Rules are fetched per-caller from system_server via [HookPolicyClient] (never world-readable).
 */
object AppTrackerBlockerHook {

    private const val LOG_TAG = "PermGuardTracker"
    private const val LOG_THROTTLE_MS = 5000L

    internal data class TrackerPolicy(
        val enabled: Boolean = false,
        val blockedRules: Set<String> = emptySet(),
        val allowedRules: Set<String> = emptySet()
    )

    private val installed = AtomicBoolean(false)
    private val logThrottle = ConcurrentHashMap<String, Long>()
    private val callbackExecutor: ExecutorService by lazy {
        Executors.newSingleThreadExecutor { runnable ->
            Thread(runnable, "PermGuardTrackerCb").apply { isDaemon = true }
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
                                    val callObj = param.thisObject
                                    val failure = IOException("Blocked by PermGuard: $host")
                                    runCatching {
                                        callbackExecutor.execute {
                                            runCatching {
                                                XposedHelpers.callMethod(callback, "onFailure", callObj, failure)
                                            }
                                        }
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

    @Suppress("UNUSED_PARAMETER")
    private fun resolvePolicy(pkg: String): TrackerPolicy {
        val conf = HookPolicyClient.get(null)
        return TrackerPolicy(
            enabled = conf.trackerEnabled && conf.trackerBlocked.isNotEmpty(),
            blockedRules = conf.trackerBlocked,
            allowedRules = conf.trackerAllowed
        )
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
