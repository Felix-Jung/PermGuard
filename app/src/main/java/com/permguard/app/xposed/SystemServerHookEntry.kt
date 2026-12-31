package com.permguard.app.xposed

import android.app.AppOpsManager
import android.content.ContentProvider
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.ResolveInfo
import android.location.Location
import android.location.LocationManager
import android.os.Binder
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.os.SystemClock
import com.permguard.app.model.PermCatalog
import de.robv.android.xposed.IXposedHookLoadPackage
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.lang.reflect.Constructor
import java.lang.reflect.Method
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * PermGuard system_server Xposed/LSPosed/Vector entry point.
 * Scope: ONLY "android" (System Framework).
 * Zero impact on app cold start; every hook callback is isolated so system_server never crashes.
 */
class SystemServerHookEntry : IXposedHookLoadPackage {

    companion object {
        private const val TAG = "PermGuardSys"
        private val LOCATION_OPS = setOf("FINE_LOCATION", "COARSE_LOCATION", "MONITOR_LOCATION")
    }

    private val opCodeToCanonicalName = ConcurrentHashMap<Int, String>()

    @Volatile
    private var opToNameMethod: Method? = null

    @Volatile
    private var syncNotedCtor4: Constructor<*>? = null

    @Volatile
    private var packageManagerServiceObj: Any? = null

    private val androidIdHooked = AtomicBoolean(false)
    private val inAppListProbe = ThreadLocal<Boolean>()

    override fun handleLoadPackage(lpparam: XC_LoadPackage.LoadPackageParam) {
        if (lpparam.packageName == "com.android.providers.settings") {
            SystemEventLogger.init()
            SystemPolicyEngine.forceReload()
            installAndroidIdHooksFromClassLoader(lpparam.classLoader)
            return
        }
        if (lpparam.packageName == "android") {
            SystemEventLogger.init()
            SystemPolicyEngine.forceReload()
            initReflectionHelpers(lpparam.classLoader)

            installAppOpsHooks(lpparam.classLoader)
            installAppListHooks(lpparam.classLoader)
            installClipboardHooks(lpparam.classLoader)
            installLocationHooks(lpparam.classLoader)
            installAndroidIdHooks(lpparam.classLoader)

            XposedBridge.log("$TAG: PermGuard system_server hooks initialized")
            return
        }
        if (lpparam.packageName != "com.permguard.app" && lpparam.packageName != "com.android.systemui") {
            runCatching {
                AppMotionSensorHook.install(lpparam)
            }
            runCatching {
                AppTrackerBlockerHook.install(lpparam)
            }
        }
    }

    private fun initReflectionHelpers(cl: ClassLoader) {
        runCatching {
            opToNameMethod = AppOpsManager::class.java.getDeclaredMethod("opToName", Int::class.javaPrimitiveType).apply {
                isAccessible = true
            }
        }
        runCatching {
            val syncClass = XposedHelpers.findClass("android.app.SyncNotedAppOp", cl)
            syncNotedCtor4 = syncClass.getDeclaredConstructor(
                Int::class.javaPrimitiveType,
                Int::class.javaPrimitiveType,
                String::class.java,
                String::class.java
            ).apply { isAccessible = true }
        }
    }

    private fun resolveOpName(code: Int): String {
        opCodeToCanonicalName[code]?.let { return it }
        val raw = try {
            opToNameMethod?.invoke(null, code) as? String
        } catch (_: Throwable) {
            null
        }
        val normalized = PermCatalog.normalizeOpName(raw)
        if (normalized.isNotEmpty()) {
            opCodeToCanonicalName[code] = normalized
        }
        return normalized
    }

    private fun resolveCallingPackage(uid: Int, explicitPkg: String? = null): String? {
        if (!explicitPkg.isNullOrBlank()) {
            SystemPolicyEngine.recordUidPackage(uid, explicitPkg)
            return explicitPkg
        }
        SystemPolicyEngine.getCachedPackage(uid)?.let { return it }

        // Fallback: ask ActivityThread.getPackageManager() or cached PMS
        val resolved = try {
            val pm = packageManagerServiceObj
                ?: XposedHelpers.callStaticMethod(
                    Class.forName("android.app.ActivityThread"),
                    "getPackageManager"
                )
            val pkgs = XposedHelpers.callMethod(pm, "getPackagesForUid", uid) as? Array<*>
            pkgs?.firstOrNull() as? String
        } catch (_: Throwable) {
            null
        }
        if (!resolved.isNullOrBlank()) {
            SystemPolicyEngine.recordUidPackage(uid, resolved)
        }
        return resolved
    }

    private fun extractPackageArg(args: Array<Any?>?): String? {
        if (args == null) return null
        val dotted = args.firstOrNull { it is String && it.contains('.') } as? String
        if (!dotted.isNullOrBlank()) return dotted
        return args.firstOrNull { it is String && it.isNotBlank() } as? String
    }

    // ------------------------------------------------------------------------
    // 1. AppOpsService Hook (foreground state + real-time override + event log)
    // ------------------------------------------------------------------------
    private fun installAppOpsHooks(cl: ClassLoader) {
        runCatching {
            val appOpsCls = XposedHelpers.findClass("com.android.server.appop.AppOpsService", cl)

            // Track UID foreground/background process state with zero IPC overhead
            val procHooks = XposedBridge.hookAllMethods(appOpsCls, "updateUidProcState", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        val args = param.args
                        if (args.size >= 2 && args[0] is Int && args[1] is Int) {
                            SystemPolicyEngine.updateUidProcState(args[0] as Int, args[1] as Int)
                        }
                    } catch (_: Throwable) {
                    }
                }
            })

            val noteTargets = mutableListOf<String>()
            val noteUnchecked = hookAppOpEntry(appOpsCls, "noteOperationUnchecked")
            if (noteUnchecked > 0) {
                noteTargets.add("noteOperationUnchecked($noteUnchecked)")
            } else {
                val noteFallback = hookAppOpEntry(appOpsCls, "noteOperation")
                if (noteFallback > 0) noteTargets.add("noteOperation($noteFallback)")
            }

            val startUnchecked = hookAppOpEntry(appOpsCls, "startOperationUnchecked")
            if (startUnchecked > 0) {
                noteTargets.add("startOperationUnchecked($startUnchecked)")
            } else {
                val startFallback = hookAppOpEntry(appOpsCls, "startOperation")
                if (startFallback > 0) noteTargets.add("startOperation($startFallback)")
            }

            val proxyHooked = hookAppOpEntry(appOpsCls, "noteProxyOperation")
            if (proxyHooked > 0) {
                noteTargets.add("noteProxyOperation($proxyHooked)")
            }

            val checkImpl = hookCheckOpEntry(appOpsCls, "checkOperationImpl")
            if (checkImpl > 0) {
                noteTargets.add("checkOperationImpl($checkImpl)")
            } else {
                val checkRaw = hookCheckOpEntry(appOpsCls, "checkOperationRaw")
                if (checkRaw > 0) noteTargets.add("checkOperationRaw($checkRaw)")
            }

            val status = if (noteTargets.isNotEmpty()) {
                "ok: proc(${procHooks.size}), ${noteTargets.joinToString(",")}"
            } else {
                "partial: proc(${procHooks.size}), no note/start target"
            }
            SystemEventLogger.setHookStatus("appops", status)
        }.onFailure {
            SystemEventLogger.setHookStatus("appops", "err: ${it.javaClass.simpleName}")
            XposedBridge.log("$TAG: installAppOpsHooks failed: ${it.message}")
        }
    }

    private fun hookAppOpEntry(appOpsCls: Class<*>, methodName: String): Int {
        val hooked = XposedBridge.hookAllMethods(appOpsCls, methodName, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    val info = extractAppOpCall(param.args) ?: return
                    val opName = resolveOpName(info.opCode)
                    if (opName.isEmpty() || opName !in PermCatalog.MONITORED_OPS) return

                    SystemPolicyEngine.recordUidPackage(info.uid, info.pkg)
                    val decision = SystemPolicyEngine.evaluate(info.pkg, info.uid, opName)

                    // When location spoofing is active (unless hard DENY), allow AppOps so
                    // LocationManagerService / LocationProviderManager can deliver fake coordinates
                    // instead of silently failing with MODE_IGNORED.
                    if (opName in LOCATION_OPS && decision.action != SystemPolicyEngine.Action.DENY &&
                        SystemPolicyEngine.shouldSpoofLocation(info.pkg, info.uid, decision)
                    ) {
                        if (decision.shouldReturnEmpty) {
                            val retType = (param.method as? Method)?.returnType
                            applyBlockedOpReturn(param, retType, AppOpsManager.MODE_ALLOWED, info)
                        }
                        return
                    }

                    if (decision.isBlocked) {
                        val targetMode = if (decision.action == SystemPolicyEngine.Action.DENY) {
                            AppOpsManager.MODE_ERRORED
                        } else {
                            AppOpsManager.MODE_IGNORED
                        }
                        val retType = (param.method as? Method)?.returnType
                        val applied = applyBlockedOpReturn(param, retType, targetMode, info)
                        if (applied) {
                            SystemEventLogger.record(
                                info.pkg,
                                opName,
                                decision.action.name,
                                "AppOps",
                                isBackground = !SystemPolicyEngine.isUidForeground(info.uid)
                            )
                        }
                    }
                } catch (_: Throwable) {
                }
            }

            override fun afterHookedMethod(param: MethodHookParam) {
                try {
                    val info = extractAppOpCall(param.args) ?: return
                    val opName = resolveOpName(info.opCode)
                    if (opName.isEmpty() || opName !in PermCatalog.MONITORED_OPS) return

                    val decision = SystemPolicyEngine.evaluate(info.pkg, info.uid, opName)

                    if (opName in LOCATION_OPS && decision.action != SystemPolicyEngine.Action.DENY &&
                        SystemPolicyEngine.shouldSpoofLocation(info.pkg, info.uid, decision)
                    ) {
                        return
                    }

                    // Fallback override if beforeHookedMethod couldn't instantiate SyncNotedAppOp directly
                    if (decision.isBlocked && param.result != null) {
                        val res = param.result
                        if (res.javaClass.name == "android.app.SyncNotedAppOp") {
                            val targetMode = if (decision.action == SystemPolicyEngine.Action.DENY) {
                                AppOpsManager.MODE_ERRORED
                            } else {
                                AppOpsManager.MODE_IGNORED
                            }
                            runCatching {
                                val currentMode = XposedHelpers.getIntField(res, "mOpMode")
                                if (currentMode != targetMode) {
                                    XposedHelpers.setIntField(res, "mOpMode", targetMode)
                                    SystemEventLogger.record(
                                        info.pkg,
                                        opName,
                                        decision.action.name,
                                        "AppOps-post",
                                        isBackground = !SystemPolicyEngine.isUidForeground(info.uid)
                                    )
                                }
                            }
                        }
                        return
                    }

                    // Log native blocks or allowed accesses when logAll is enabled
                    val actualMode = readOpModeFromResult(param.result)
                    val isBg = !SystemPolicyEngine.isUidForeground(info.uid)
                    if (actualMode == AppOpsManager.MODE_IGNORED || actualMode == AppOpsManager.MODE_ERRORED) {
                        val actionName = if (actualMode == AppOpsManager.MODE_ERRORED) "DENY" else "IGNORE"
                        SystemEventLogger.record(info.pkg, opName, actionName, "AppOps-sys", isBackground = isBg)
                    } else if (decision.shouldLog && actualMode == AppOpsManager.MODE_ALLOWED) {
                        SystemEventLogger.record(info.pkg, opName, "ALLOW", "AppOps", isBackground = isBg)
                    }
                } catch (_: Throwable) {
                }
            }
        })
        return hooked.size
    }

    private fun hookCheckOpEntry(appOpsCls: Class<*>, methodName: String): Int {
        val hooked = XposedBridge.hookAllMethods(appOpsCls, methodName, object : XC_MethodHook() {
            override fun beforeHookedMethod(param: MethodHookParam) {
                try {
                    val retType = (param.method as? Method)?.returnType
                    if (retType != Int::class.javaPrimitiveType && retType != Integer::class.java) return

                    val info = extractAppOpCall(param.args) ?: return
                    val opName = resolveOpName(info.opCode)
                    if (opName.isEmpty() || opName !in PermCatalog.MONITORED_OPS) return

                    SystemPolicyEngine.recordUidPackage(info.uid, info.pkg)
                    val decision = SystemPolicyEngine.evaluate(info.pkg, info.uid, opName)
                    if (opName in LOCATION_OPS && decision.action != SystemPolicyEngine.Action.DENY &&
                        SystemPolicyEngine.shouldSpoofLocation(info.pkg, info.uid, decision)
                    ) {
                        if (decision.shouldReturnEmpty) {
                            param.result = AppOpsManager.MODE_ALLOWED
                        }
                        return
                    }
                    if (decision.isBlocked) {
                        val targetMode = if (decision.action == SystemPolicyEngine.Action.DENY) {
                            AppOpsManager.MODE_ERRORED
                        } else {
                            AppOpsManager.MODE_IGNORED
                        }
                        param.result = targetMode
                        SystemEventLogger.record(
                            info.pkg,
                            opName,
                            decision.action.name,
                            "AppOps-check",
                            isBackground = !SystemPolicyEngine.isUidForeground(info.uid)
                        )
                    }
                } catch (_: Throwable) {
                }
            }
        })
        return hooked.size
    }

    private data class AppOpCallInfo(
        val opCode: Int,
        val uid: Int,
        val pkg: String,
        val attributionTag: String?
    )

    private fun extractAppOpCall(args: Array<Any?>?): AppOpCallInfo? {
        if (args == null || args.size < 2) return null
        // 1. Standard noteOperation/checkOperationImpl/checkOperationRaw(int code, int uid, String packageName, ...)
        //    and startOperation(IBinder token, int code, int uid, String packageName, ...)
        if (args.size >= 3) {
            for (i in 0 until minOf(args.size - 2, 3)) {
                if (args[i] is Int && args[i + 1] is Int && args[i + 2] is String) {
                    val code = args[i] as Int
                    val uid = args[i + 1] as Int
                    val pkg = args[i + 2] as String
                    if (code in 0..300 && uid >= 10000 && pkg.isNotEmpty()) {
                        val attr = if (args.size > i + 3) args[i + 3] as? String else null
                        return AppOpCallInfo(code, uid, pkg, attr)
                    }
                }
            }
        }
        // 2. Proxy op: noteProxyOperation(int code, AttributionSource attributionSource, ...)
        if (args[0] is Int && args[1]?.javaClass?.name == "android.content.AttributionSource") {
            val code = args[0] as Int
            if (code !in 0..300) return null
            return extractFromAttributionSource(code, args[1]!!)
        }
        return null
    }

    private fun extractFromAttributionSource(code: Int, rootSource: Any): AppOpCallInfo? {
        return try {
            var current: Any? = rootSource
            var candidate: AppOpCallInfo? = null
            var depth = 0
            while (current != null && depth < 4) {
                val uid = XposedHelpers.callMethod(current, "getUid") as? Int ?: -1
                val pkg = XposedHelpers.callMethod(current, "getPackageName") as? String
                val attr = XposedHelpers.callMethod(current, "getAttributionTag") as? String
                if (uid >= 10000 && !pkg.isNullOrBlank() && !SystemPolicyEngine.isProtectedPackage(pkg, uid)) {
                    candidate = AppOpCallInfo(code, uid, pkg, attr)
                }
                current = XposedHelpers.callMethod(current, "getNext")
                depth++
            }
            candidate
        } catch (_: Throwable) {
            null
        }
    }

    private fun applyBlockedOpReturn(
        param: XC_MethodHook.MethodHookParam,
        returnType: Class<*>?,
        targetMode: Int,
        info: AppOpCallInfo
    ): Boolean {
        if (returnType == null) return false
        if (returnType == Int::class.javaPrimitiveType || returnType == Integer::class.java) {
            param.result = targetMode
            return true
        }
        if (returnType.name == "android.app.SyncNotedAppOp") {
            val ctor = syncNotedCtor4 ?: return false
            return try {
                param.result = ctor.newInstance(targetMode, info.opCode, info.attributionTag, info.pkg)
                true
            } catch (_: Throwable) {
                false
            }
        }
        return false
    }

    private fun readOpModeFromResult(result: Any?): Int {
        if (result == null) return -1
        if (result is Int) return result
        if (result.javaClass.name == "android.app.SyncNotedAppOp") {
            return try {
                XposedHelpers.getIntField(result, "mOpMode")
            } catch (_: Throwable) {
                -1
            }
        }
        return -1
    }

    // ------------------------------------------------------------------------
    // 2. App List Hook (ComputerEngine / PackageManagerService -> silent empty list)
    // ------------------------------------------------------------------------
    private fun installAppListHooks(cl: ClassLoader) {
        runCatching {
            val targetCls = runCatching {
                XposedHelpers.findClass("com.android.server.pm.ComputerEngine", cl)
            }.getOrElse {
                XposedHelpers.findClass("com.android.server.pm.PackageManagerService", cl)
            }

            // Capture PMS instance for fallback UID->pkg resolution
            runCatching {
                val pmsCls = XposedHelpers.findClass("com.android.server.pm.PackageManagerService", cl)
                XposedBridge.hookAllConstructors(pmsCls, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (packageManagerServiceObj == null) {
                            packageManagerServiceObj = param.thisObject
                        }
                    }
                })
            }

            var totalHooked = 0
            val methods = listOf(
                "getInstalledPackages",
                "getInstalledPackagesBody",
                "getInstalledApplications",
                "queryIntentActivitiesInternal"
            )

            methods.forEach { methodName ->
                val set = XposedBridge.hookAllMethods(targetCls, methodName, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            val result = param.result ?: return
                            val callingUid = Binder.getCallingUid()
                            if (callingUid < 10000) return

                            val callingPkg = resolveCallingPackage(callingUid) ?: return
                            val decision = SystemPolicyEngine.evaluate(callingPkg, callingUid, "GET_INSTALLED_APPS")

                            val isBg = !SystemPolicyEngine.isUidForeground(callingUid)
                            if (!decision.isBlocked) {
                                if (decision.shouldLog && methodName != "queryIntentActivitiesInternal") {
                                    SystemEventLogger.record(callingPkg, "GET_INSTALLED_APPS", "ALLOW", methodName, isBackground = isBg)
                                }
                                return
                            }

                            val filteredCount = filterPackageListResult(param, result, callingPkg)
                            if (filteredCount >= 0) {
                                SystemEventLogger.record(
                                    callingPkg,
                                    "GET_INSTALLED_APPS",
                                    decision.action.name,
                                    "$methodName(hidden=$filteredCount)",
                                    isBackground = isBg
                                )
                            }
                        } catch (_: Throwable) {
                        }
                    }
                })
                totalHooked += set.size
            }

            val probeMethods = listOf("getPackageInfo", "getApplicationInfo")
            probeMethods.forEach { methodName ->
                val set = XposedBridge.hookAllMethods(targetCls, methodName, object : XC_MethodHook() {
                    override fun afterHookedMethod(param: MethodHookParam) {
                        if (inAppListProbe.get() == true) return
                        try {
                            val result = param.result ?: return
                            if (result !is PackageInfo && result !is ApplicationInfo) return

                            val callingUid = Binder.getCallingUid()
                            if (callingUid < 10000) return

                            val requestedPkg = param.args?.firstOrNull() as? String
                            if (requestedPkg.isNullOrBlank()) return
                            if (SystemPolicyEngine.isEssentialVisiblePackage(requestedPkg)) return

                            inAppListProbe.set(true)
                            try {
                                val callingPkg = resolveCallingPackage(callingUid) ?: return
                                if (requestedPkg == callingPkg) return
                                if (SystemPolicyEngine.isProtectedPackage(callingPkg, callingUid)) return

                                val decision = SystemPolicyEngine.evaluate(callingPkg, callingUid, "GET_INSTALLED_APPS")
                                if (decision.isBlocked) {
                                    param.result = null
                                    SystemEventLogger.record(
                                        callingPkg,
                                        "GET_INSTALLED_APPS",
                                        decision.action.name,
                                        "$methodName($requestedPkg)",
                                        isBackground = !SystemPolicyEngine.isUidForeground(callingUid)
                                    )
                                }
                            } finally {
                                inAppListProbe.set(false)
                            }
                        } catch (_: Throwable) {
                        }
                    }
                })
                totalHooked += set.size
            }

            SystemEventLogger.setHookStatus("applist", "ok: ${targetCls.simpleName}($totalHooked)")
        }.onFailure {
            SystemEventLogger.setHookStatus("applist", "err: ${it.javaClass.simpleName}")
            XposedBridge.log("$TAG: installAppListHooks failed: ${it.message}")
        }
    }

    /**
     * Filters List or ParceledListSlice to keep only caller's own package and essential system components.
     * Safely handles immutable lists by replacing param.result when needed.
     */
    private fun filterPackageListResult(
        param: XC_MethodHook.MethodHookParam,
        result: Any,
        callingPkg: String
    ): Int {
        val isSlice = result.javaClass.name == "android.content.pm.ParceledListSlice"
        val rawList: List<*>? = when {
            result is List<*> -> result
            isSlice -> runCatching { XposedHelpers.callMethod(result, "getList") as? List<*> }.getOrNull()
            else -> null
        }
        if (rawList == null || rawList.isEmpty()) return -1

        val kept = ArrayList<Any?>(rawList.size)
        var hidden = 0
        for (item in rawList) {
            val itemPkg = when (item) {
                is PackageInfo -> item.packageName
                is ApplicationInfo -> item.packageName
                is ResolveInfo -> item.activityInfo?.packageName
                    ?: item.serviceInfo?.packageName
                    ?: item.providerInfo?.packageName
                else -> null
            }
            val keep = itemPkg == null ||
                itemPkg == callingPkg ||
                SystemPolicyEngine.isEssentialVisiblePackage(itemPkg)
            if (keep) {
                kept.add(item)
            } else {
                hidden++
            }
        }
        if (hidden == 0) return 0

        if (isSlice) {
            val mutated = runCatching {
                @Suppress("UNCHECKED_CAST")
                val mutable = rawList as MutableList<Any?>
                mutable.clear()
                mutable.addAll(kept)
                true
            }.getOrDefault(false)
            if (!mutated) {
                runCatching {
                    val ctor = result.javaClass.getConstructor(List::class.java)
                    param.result = ctor.newInstance(kept)
                }
            }
        } else {
            param.result = kept
        }
        return hidden
    }

    // ------------------------------------------------------------------------
    // 3. ClipboardService Hook (foreground-only & silent empty clipboard)
    // ------------------------------------------------------------------------
    private fun installClipboardHooks(cl: ClassLoader) {
        runCatching {
            val clipCls = XposedHelpers.findClass("com.android.server.clipboard.ClipboardService\$ClipboardImpl", cl)
            var hookedCount = 0

            val nullMethods = listOf("getPrimaryClip", "getPrimaryClipDescription")
            nullMethods.forEach { methodName ->
                val set = XposedBridge.hookAllMethods(clipCls, methodName, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            val uid = Binder.getCallingUid()
                            if (uid < 10000) return
                            val explicitPkg = extractPackageArg(param.args)
                            val pkg = resolveCallingPackage(uid, explicitPkg) ?: return
                            val decision = SystemPolicyEngine.evaluate(pkg, uid, "READ_CLIPBOARD")
                            val isBg = !SystemPolicyEngine.isUidForeground(uid)
                            if (decision.isBlocked) {
                                param.result = null
                                SystemEventLogger.record(pkg, "READ_CLIPBOARD", decision.action.name, methodName, isBackground = isBg)
                            } else if (decision.shouldLog && methodName == "getPrimaryClip") {
                                SystemEventLogger.record(pkg, "READ_CLIPBOARD", "ALLOW", methodName, isBackground = isBg)
                            }
                        } catch (_: Throwable) {
                        }
                    }
                })
                hookedCount += set.size
            }

            val boolMethods = listOf("hasPrimaryClip", "hasClipboardText")
            boolMethods.forEach { methodName ->
                val set = XposedBridge.hookAllMethods(clipCls, methodName, object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            val uid = Binder.getCallingUid()
                            if (uid < 10000) return
                            val explicitPkg = extractPackageArg(param.args)
                            val pkg = resolveCallingPackage(uid, explicitPkg) ?: return
                            val decision = SystemPolicyEngine.evaluate(pkg, uid, "READ_CLIPBOARD")
                            if (decision.isBlocked) {
                                param.result = false
                                SystemEventLogger.record(
                                    pkg,
                                    "READ_CLIPBOARD",
                                    decision.action.name,
                                    methodName,
                                    isBackground = !SystemPolicyEngine.isUidForeground(uid)
                                )
                            }
                        } catch (_: Throwable) {
                        }
                    }
                })
                hookedCount += set.size
            }

            val writeSet = XposedBridge.hookAllMethods(clipCls, "setPrimaryClip", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        val uid = Binder.getCallingUid()
                        if (uid < 10000) return
                        val explicitPkg = extractPackageArg(param.args)
                        val pkg = resolveCallingPackage(uid, explicitPkg) ?: return
                        val decision = SystemPolicyEngine.evaluate(pkg, uid, "WRITE_CLIPBOARD")
                        val isBg = !SystemPolicyEngine.isUidForeground(uid)
                        if (decision.isBlocked) {
                            param.result = null
                            SystemEventLogger.record(pkg, "WRITE_CLIPBOARD", decision.action.name, "setPrimaryClip", isBackground = isBg)
                        } else if (decision.shouldLog) {
                            SystemEventLogger.record(pkg, "WRITE_CLIPBOARD", "ALLOW", "setPrimaryClip", isBackground = isBg)
                        }
                    } catch (_: Throwable) {
                    }
                }
            })
            hookedCount += writeSet.size

            SystemEventLogger.setHookStatus("clipboard", "ok: ClipboardImpl($hookedCount)")
        }.onFailure {
            SystemEventLogger.setHookStatus("clipboard", "err: ${it.javaClass.simpleName}")
            XposedBridge.log("$TAG: installClipboardHooks failed: ${it.message}")
        }
    }

    // ------------------------------------------------------------------------
    // 4. LocationManagerService & LocationProviderManager Hooks
    //    (Full Android 12–17 fake location delivery + silent null blocking)
    // ------------------------------------------------------------------------
    private fun buildFakeLocation(
        provider: String?,
        snap: SystemPolicyEngine.PolicySnapshot
    ): Location {
        val prov = provider?.takeIf { it.isNotBlank() } ?: LocationManager.GPS_PROVIDER
        return Location(prov).apply {
            latitude = snap.fakeLatitude.coerceIn(-90.0, 90.0)
            longitude = snap.fakeLongitude.coerceIn(-180.0, 180.0)
            altitude = 38.0
            accuracy = 10f
            speed = 0f
            bearing = 0f
            time = System.currentTimeMillis()
            elapsedRealtimeNanos = SystemClock.elapsedRealtimeNanos()
            if (Build.VERSION.SDK_INT >= 31) {
                runCatching { XposedHelpers.callMethod(this, "setMock", false) }
            }
        }
    }

    private fun extractCallerIdentity(identity: Any?): Pair<String, Int>? {
        if (identity == null) return null
        return try {
            val pkg = XposedHelpers.callMethod(identity, "getPackageName") as? String
            val uid = XposedHelpers.callMethod(identity, "getUid") as? Int ?: -1
            if (pkg.isNullOrBlank() || uid < 0) null else (pkg to uid)
        } catch (_: Throwable) {
            null
        }
    }

    private fun createFakeLocationResult(
        cl: ClassLoader,
        originalResult: Any?,
        provider: String?,
        snap: SystemPolicyEngine.PolicySnapshot
    ): Any? {
        if (originalResult != null) {
            val mapped = runCatching {
                val mapper = java.util.function.Function<Location, Location> { orig ->
                    buildFakeLocation(orig.provider ?: provider, snap)
                }
                XposedHelpers.callMethod(originalResult, "map", mapper)
            }.getOrNull()
            if (mapped != null) return mapped
        }
        return runCatching {
            val resCls = XposedHelpers.findClass("android.location.LocationResult", cl)
            XposedHelpers.callStaticMethod(resCls, "create", listOf(buildFakeLocation(provider, snap)))
        }.getOrNull()
    }

    private fun evaluateLocationBlocked(pkg: String, uid: Int): Pair<SystemPolicyEngine.Decision, String>? {
        val fine = SystemPolicyEngine.evaluate(pkg, uid, "FINE_LOCATION")
        if (fine.isBlocked) return fine to "FINE_LOCATION"
        val coarse = SystemPolicyEngine.evaluate(pkg, uid, "COARSE_LOCATION")
        if (coarse.isBlocked) return coarse to "COARSE_LOCATION"
        return null
    }

    private fun installLocationHooks(cl: ClassLoader) {
        runCatching {
            var lmsCount = 0
            var lpmCount = 0

            // 4A. LocationManagerService (getLastLocation, getCurrentLocation, registerLocationListener)
            runCatching {
                val locCls = XposedHelpers.findClass("com.android.server.location.LocationManagerService", cl)

                lmsCount += XposedBridge.hookAllMethods(locCls, "getLastLocation", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            val uid = Binder.getCallingUid()
                            if (uid < 10000) return
                            val explicitPkg = extractPackageArg(param.args)
                            val pkg = resolveCallingPackage(uid, explicitPkg) ?: return
                            if (SystemPolicyEngine.isProtectedPackage(pkg, uid)) return

                            val blocked = evaluateLocationBlocked(pkg, uid)
                            if (SystemPolicyEngine.shouldSpoofLocation(pkg, uid, blocked?.first)) {
                                val retType = (param.method as? Method)?.returnType
                                if (retType == null || retType == Location::class.java || retType.isAssignableFrom(Location::class.java)) {
                                    val snap = SystemPolicyEngine.getSnapshot()
                                    val provider = param.args?.firstOrNull() as? String
                                    val fakeLoc = buildFakeLocation(provider, snap)
                                    param.result = fakeLoc
                                    val coordStr = String.format(Locale.US, "%.4f,%.4f", fakeLoc.latitude, fakeLoc.longitude)
                                    SystemEventLogger.record(
                                        pkg,
                                        blocked?.second ?: "FINE_LOCATION",
                                        "FAKE",
                                        "getLastLocation($coordStr)",
                                        isBackground = !SystemPolicyEngine.isUidForeground(uid)
                                    )
                                }
                                return
                            }

                            val isBg = !SystemPolicyEngine.isUidForeground(uid)
                            if (blocked != null) {
                                param.result = null
                                SystemEventLogger.record(pkg, blocked.second, blocked.first.action.name, "getLastLocation", isBackground = isBg)
                            } else if (SystemPolicyEngine.getSnapshot().logAll) {
                                SystemEventLogger.record(pkg, "FINE_LOCATION", "ALLOW", "getLastLocation", isBackground = isBg)
                            }
                        } catch (_: Throwable) {
                        }
                    }
                }).size

                lmsCount += XposedBridge.hookAllMethods(locCls, "getCurrentLocation", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            val uid = Binder.getCallingUid()
                            if (uid < 10000) return
                            val explicitPkg = extractPackageArg(param.args)
                            val pkg = resolveCallingPackage(uid, explicitPkg) ?: return
                            if (SystemPolicyEngine.isProtectedPackage(pkg, uid)) return

                            val blocked = evaluateLocationBlocked(pkg, uid)
                            val callback = param.args?.firstOrNull { arg ->
                                arg != null && (arg.javaClass.name.contains("ILocationCallback") ||
                                    arg.javaClass.interfaces.any { it.name == "android.location.ILocationCallback" })
                            } ?: param.args?.getOrNull(2)
                            if (SystemPolicyEngine.shouldSpoofLocation(pkg, uid, blocked?.first) && callback != null) {
                                val snap = SystemPolicyEngine.getSnapshot()
                                val provider = param.args?.firstOrNull() as? String
                                val fakeLoc = buildFakeLocation(provider, snap)
                                SystemEventLogger.postDelayed(60L) {
                                    runCatching { XposedHelpers.callMethod(callback, "onLocation", fakeLoc) }
                                }
                                param.result = runCatching {
                                    XposedHelpers.callStaticMethod(CancellationSignal::class.java, "createTransport")
                                }.getOrNull()
                                val coordStr = String.format(Locale.US, "%.4f,%.4f", fakeLoc.latitude, fakeLoc.longitude)
                                SystemEventLogger.record(
                                    pkg,
                                    blocked?.second ?: "FINE_LOCATION",
                                    "FAKE",
                                    "getCurrentLocation($coordStr)",
                                    isBackground = !SystemPolicyEngine.isUidForeground(uid)
                                )
                                return
                            }

                            if (blocked != null) {
                                if (callback != null) {
                                    SystemEventLogger.postDelayed(30L) {
                                        runCatching { XposedHelpers.callMethod(callback, "onLocation", null) }
                                    }
                                }
                                param.result = runCatching {
                                    XposedHelpers.callStaticMethod(CancellationSignal::class.java, "createTransport")
                                }.getOrNull()
                                SystemEventLogger.record(
                                    pkg,
                                    blocked.second,
                                    blocked.first.action.name,
                                    "getCurrentLocation",
                                    isBackground = !SystemPolicyEngine.isUidForeground(uid)
                                )
                            }
                        } catch (_: Throwable) {
                        }
                    }
                }).size

                lmsCount += XposedBridge.hookAllMethods(locCls, "registerLocationListener", object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            val uid = Binder.getCallingUid()
                            if (uid < 10000) return
                            val explicitPkg = extractPackageArg(param.args)
                            val pkg = resolveCallingPackage(uid, explicitPkg) ?: return
                            if (SystemPolicyEngine.isProtectedPackage(pkg, uid)) return

                            val blocked = evaluateLocationBlocked(pkg, uid)
                            // When spoofing, allow registration to proceed so acceptLocationChange rewrites
                            // all fixes AND afterHookedMethod immediately pushes an indoor fake fix.
                            if (SystemPolicyEngine.shouldSpoofLocation(pkg, uid, blocked?.first)) {
                                return
                            }

                            val isBg = !SystemPolicyEngine.isUidForeground(uid)
                            if (blocked != null) {
                                val retType = (param.method as? Method)?.returnType
                                if (retType == Void.TYPE || retType == null || !retType.isPrimitive) {
                                    param.result = null
                                    SystemEventLogger.record(pkg, blocked.second, blocked.first.action.name, "registerLocationListener", isBackground = isBg)
                                }
                            } else if (SystemPolicyEngine.getSnapshot().logAll) {
                                SystemEventLogger.record(pkg, "FINE_LOCATION", "ALLOW", "registerLocationListener", isBackground = isBg)
                            }
                        } catch (_: Throwable) {
                        }
                    }

                    override fun afterHookedMethod(param: MethodHookParam) {
                        try {
                            if (param.hasThrowable()) return
                            val uid = Binder.getCallingUid()
                            if (uid < 10000) return
                            val explicitPkg = extractPackageArg(param.args)
                            val pkg = resolveCallingPackage(uid, explicitPkg) ?: return
                            if (SystemPolicyEngine.isProtectedPackage(pkg, uid)) return

                            val blocked = evaluateLocationBlocked(pkg, uid)
                            if (!SystemPolicyEngine.shouldSpoofLocation(pkg, uid, blocked?.first)) return

                            val listener = param.args?.firstOrNull { arg ->
                                arg != null && (arg.javaClass.name.contains("ILocationListener") ||
                                    arg.javaClass.interfaces.any { it.name == "android.location.ILocationListener" })
                            } ?: param.args?.getOrNull(2) ?: return
                            val provider = param.args?.firstOrNull() as? String
                            val snap = SystemPolicyEngine.getSnapshot()
                            val fakeLoc = buildFakeLocation(provider, snap)
                            // Push an immediate synthetic fix off-thread so maps snap to fake coords even indoors
                            SystemEventLogger.postDelayed(150L) {
                                runCatching {
                                    XposedHelpers.callMethod(listener, "onLocationChanged", listOf(fakeLoc), null)
                                }.onFailure {
                                    runCatching {
                                        XposedHelpers.callMethod(listener, "onLocationChanged", fakeLoc)
                                    }
                                }
                            }
                            val coordStr = String.format(Locale.US, "%.4f,%.4f", fakeLoc.latitude, fakeLoc.longitude)
                            SystemEventLogger.record(
                                pkg,
                                blocked?.second ?: "FINE_LOCATION",
                                "FAKE",
                                "registerLocationListener($coordStr)",
                                isBackground = !SystemPolicyEngine.isUidForeground(uid)
                            )
                        } catch (_: Throwable) {
                        }
                    }
                }).size
            }

            // 4B. LocationProviderManager (Android 12–17 delivery, cached last location, global provider feed)
            runCatching {
                val lpmCls = XposedHelpers.findClassIfExists(
                    "com.android.server.location.provider.LocationProviderManager",
                    cl
                )
                if (lpmCls != null) {
                    // Rewrite LocationResult on global fake mode so GPS/Network/Fused/Passive & GMS all receive fake coords
                    lpmCount += XposedBridge.hookAllMethods(lpmCls, "processReportedLocation", object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            try {
                                if (!SystemPolicyEngine.isGlobalFakeLocationEnabled()) return
                                val origResult = param.result ?: return
                                val snap = SystemPolicyEngine.getSnapshot()
                                val providerName = runCatching {
                                    XposedHelpers.getObjectField(param.thisObject, "mName") as? String
                                }.getOrNull()
                                val fakeResult = createFakeLocationResult(cl, origResult, providerName, snap)
                                if (fakeResult != null) {
                                    param.result = fakeResult
                                }
                            } catch (_: Throwable) {
                            }
                        }
                    }).size

                    // Override cached last location per CallerIdentity
                    lpmCount += XposedBridge.hookAllMethods(lpmCls, "getLastLocation", object : XC_MethodHook() {
                        override fun afterHookedMethod(param: MethodHookParam) {
                            try {
                                val args = param.args ?: return
                                val idPair = extractCallerIdentity(args.getOrNull(1)) ?: return
                                val (pkg, uid) = idPair
                                if (uid < 10000 || SystemPolicyEngine.isProtectedPackage(pkg, uid)) return

                                val blocked = evaluateLocationBlocked(pkg, uid)
                                if (SystemPolicyEngine.shouldSpoofLocation(pkg, uid, blocked?.first)) {
                                    val snap = SystemPolicyEngine.getSnapshot()
                                    val providerName = runCatching {
                                        XposedHelpers.getObjectField(param.thisObject, "mName") as? String
                                    }.getOrNull()
                                    val fakeLoc = buildFakeLocation(providerName, snap)
                                    param.result = fakeLoc
                                    val coordStr = String.format(Locale.US, "%.4f,%.4f", fakeLoc.latitude, fakeLoc.longitude)
                                    SystemEventLogger.record(
                                        pkg,
                                        blocked?.second ?: "FINE_LOCATION",
                                        "FAKE",
                                        "LPM.getLastLocation($coordStr)",
                                        isBackground = !SystemPolicyEngine.isUidForeground(uid)
                                    )
                                }
                            } catch (_: Throwable) {
                            }
                        }
                    }).size
                }

                // Rewrite delivered LocationResult for every listener / PendingIntent / getCurrentLocation registration
                val regHook = object : XC_MethodHook() {
                    override fun beforeHookedMethod(param: MethodHookParam) {
                        try {
                            val args = param.args
                            if (args == null || args.isEmpty() || args[0] == null) return
                            val identity = runCatching {
                                XposedHelpers.callMethod(param.thisObject, "getIdentity")
                            }.getOrNull()
                            val (pkg, uid) = extractCallerIdentity(identity) ?: return
                            if (uid < 10000 || SystemPolicyEngine.isProtectedPackage(pkg, uid)) return

                            val blocked = evaluateLocationBlocked(pkg, uid)
                            if (SystemPolicyEngine.shouldSpoofLocation(pkg, uid, blocked?.first)) {
                                val snap = SystemPolicyEngine.getSnapshot()
                                val providerName = runCatching {
                                    val outer = XposedHelpers.getObjectField(param.thisObject, "this\$0")
                                    XposedHelpers.getObjectField(outer, "mName") as? String
                                }.getOrNull()
                                val fakeResult = createFakeLocationResult(cl, args[0], providerName, snap)
                                if (fakeResult != null) {
                                    args[0] = fakeResult
                                    val coordStr = String.format(Locale.US, "%.4f,%.4f", snap.fakeLatitude, snap.fakeLongitude)
                                    SystemEventLogger.record(
                                        pkg,
                                        blocked?.second ?: "FINE_LOCATION",
                                        "FAKE",
                                        "deliverLocation($coordStr)",
                                        isBackground = !SystemPolicyEngine.isUidForeground(uid)
                                    )
                                }
                            }
                        } catch (_: Throwable) {
                        }
                    }
                }

                listOf(
                    "com.android.server.location.provider.LocationProviderManager\$LocationRegistration",
                    "com.android.server.location.provider.LocationProviderManager\$GetCurrentLocationListenerRegistration"
                ).forEach { regClsName ->
                    val regCls = XposedHelpers.findClassIfExists(regClsName, cl)
                    if (regCls != null) {
                        lpmCount += XposedBridge.hookAllMethods(regCls, "acceptLocationChange", regHook).size
                    }
                }
            }

            SystemEventLogger.setHookStatus("location", "ok: LMS($lmsCount), LPM($lpmCount)")
        }.onFailure {
            SystemEventLogger.setHookStatus("location", "err: ${it.javaClass.simpleName}")
            XposedBridge.log("$TAG: installLocationHooks failed: ${it.message}")
        }
    }

    // ------------------------------------------------------------------------
    // 5. Android ID Hook (SettingsProvider -> deterministic 16-hex spoof)
    // ------------------------------------------------------------------------
    private fun installAndroidIdHooks(cl: ClassLoader) {
        runCatching {
            val directCls = XposedHelpers.findClassIfExists("com.android.providers.settings.SettingsProvider", cl)
            if (directCls != null) {
                hookSettingsProviderClass(directCls)
                return
            }

            // SettingsProvider runs inside system_server under its own LoadedApk ClassLoader.
            // Catch its class the moment system_server instantiates SettingsProvider, then unhook.
            var ctorUnhooks: Set<XC_MethodHook.Unhook>? = null
            ctorUnhooks = XposedBridge.hookAllConstructors(ContentProvider::class.java, object : XC_MethodHook() {
                override fun afterHookedMethod(param: MethodHookParam) {
                    if (androidIdHooked.get()) {
                        ctorUnhooks?.forEach { runCatching { it.unhook() } }
                        ctorUnhooks = null
                        return
                    }
                    try {
                        val instance = param.thisObject ?: return
                        if (instance.javaClass.name == "com.android.providers.settings.SettingsProvider") {
                            hookSettingsProviderClass(instance.javaClass)
                            if (androidIdHooked.get()) {
                                ctorUnhooks?.forEach { runCatching { it.unhook() } }
                                ctorUnhooks = null
                            }
                        }
                    } catch (_: Throwable) {
                    }
                }
            })
            if (!androidIdHooked.get()) {
                SystemEventLogger.setHookStatus("android_id", "ok: awaiting SettingsProvider")
            }
        }.onFailure {
            SystemEventLogger.setHookStatus("android_id", "err: ${it.javaClass.simpleName}")
            XposedBridge.log("$TAG: installAndroidIdHooks failed: ${it.message}")
        }
    }

    private fun installAndroidIdHooksFromClassLoader(cl: ClassLoader) {
        runCatching {
            val cls = XposedHelpers.findClassIfExists("com.android.providers.settings.SettingsProvider", cl)
            if (cls != null) {
                hookSettingsProviderClass(cls)
            }
        }.onFailure {
            SystemEventLogger.setHookStatus("android_id", "err: ${it.javaClass.simpleName}")
        }
    }

    private fun hookSettingsProviderClass(settingsProviderCls: Class<*>) {
        if (!androidIdHooked.compareAndSet(false, true)) return
        runCatching {
            val hooked = XposedBridge.hookAllMethods(settingsProviderCls, "call", object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        val args = param.args ?: return
                        val method = when {
                            args.size >= 4 && args[1] is String -> args[1] as String
                            args.isNotEmpty() && args[0] is String -> args[0] as String
                            else -> return
                        }
                        if (method != AppHookConf.METHOD) return
                        val uid = Binder.getCallingUid()
                        if (uid < 10000) {
                            param.result = null
                            return
                        }
                        val explicitPkg = runCatching {
                            XposedHelpers.callMethod(param.thisObject, "getCallingPackage") as? String
                        }.getOrNull()
                        val pkg = resolveCallingPackage(uid, explicitPkg)
                        param.result = SystemPolicyEngine.hookConfFor(pkg, uid)?.toBundle()
                    } catch (_: Throwable) {
                    }
                }

                override fun afterHookedMethod(param: MethodHookParam) {
                    try {
                        val args = param.args ?: return
                        val method: String?
                        val name: String?
                        when {
                            args.size >= 4 && args[1] is String && args[2] is String -> {
                                method = args[1] as String
                                name = args[2] as String
                            }
                            args.size >= 2 && args[0] is String && args[1] is String -> {
                                method = args[0] as String
                                name = args[1] as String
                            }
                            else -> return
                        }
                        if (method != "GET_secure" || name != "android_id") return

                        val uid = Binder.getCallingUid()
                        if (uid < 10000) return

                        val explicitPkg = runCatching {
                            XposedHelpers.callMethod(param.thisObject, "getCallingPackage") as? String
                        }.getOrNull()
                        val pkg = resolveCallingPackage(uid, explicitPkg) ?: return
                        if (!SystemPolicyEngine.shouldSpoofAndroidId(pkg, uid)) return

                        val resultBundle = param.result as? Bundle ?: return
                        val fakeId = SystemPolicyEngine.generateFakeAndroidId(pkg)
                        if (resultBundle.getString("value") == fakeId && !resultBundle.containsKey("_track_generation")) {
                            return
                        }

                        val spoofed = Bundle(resultBundle)
                        spoofed.putString("value", fakeId)
                        spoofed.remove("_track_generation")
                        spoofed.remove("_generation")
                        spoofed.remove("_generation_index")
                        param.result = spoofed
                        SystemEventLogger.record(
                            pkg,
                            "ANDROID_ID",
                            "FAKE",
                            "android_id=$fakeId",
                            isBackground = !SystemPolicyEngine.isUidForeground(uid)
                        )
                    } catch (_: Throwable) {
                    }
                }
            })
            val status = if (hooked.isNotEmpty()) {
                "ok: SettingsProvider(${hooked.size})"
            } else {
                "partial: SettingsProvider(0)"
            }
            SystemEventLogger.setHookStatus("android_id", status)
        }.onFailure {
            androidIdHooked.set(false)
            SystemEventLogger.setHookStatus("android_id", "err: ${it.javaClass.simpleName}")
            XposedBridge.log("$TAG: hookSettingsProviderClass failed: ${it.message}")
        }
    }
}
