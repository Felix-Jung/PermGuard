package com.permguard.app.xposed

import android.app.ActivityManager
import android.content.Context
import android.hardware.Sensor
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import com.permguard.app.data.PolicyStore
import com.permguard.app.model.PermMode
import de.robv.android.xposed.XC_MethodHook
import de.robv.android.xposed.XposedBridge
import de.robv.android.xposed.XposedHelpers
import de.robv.android.xposed.callbacks.XC_LoadPackage
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Surgical app-process sensor hook (Path B) for Gravity & Motion Sensors ("防摇一摇").
 * Blocks ONLY gravity/accelerometer/gyroscope/linear-acceleration/rotation-vector/significant-motion
 * while keeping Light, Proximity, Pressure, Magnetic Field, etc. completely untouched.
 *
 * Hot-reloads policy from Settings.Global (`permguard_motion_conf`) with a 2s cache.
 */
object AppMotionSensorHook {

    private const val LOG_TAG = "PermGuardSensor"
    private const val CACHE_TTL_MS = 2000L
    private const val LOG_THROTTLE_MS = 2000L

    val BLOCKED_MOTION_TYPES: Set<Int> = setOf(
        Sensor.TYPE_ACCELEROMETER,              // 1
        @Suppress("DEPRECATION")
        Sensor.TYPE_ORIENTATION,                // 3
        Sensor.TYPE_GYROSCOPE,                  // 4
        Sensor.TYPE_GRAVITY,                    // 9
        Sensor.TYPE_LINEAR_ACCELERATION,        // 10
        Sensor.TYPE_ROTATION_VECTOR,            // 11
        Sensor.TYPE_GAME_ROTATION_VECTOR,       // 15
        Sensor.TYPE_GYROSCOPE_UNCALIBRATED,     // 16
        Sensor.TYPE_SIGNIFICANT_MOTION,         // 17
        Sensor.TYPE_GEOMAGNETIC_ROTATION_VECTOR,// 20
        Sensor.TYPE_ACCELEROMETER_UNCALIBRATED  // 35
    )

    private val installed = AtomicBoolean(false)
    private val logThrottle = ConcurrentHashMap<String, Long>()

    @Volatile
    private var cachedMode: PermMode = PermMode.DEFAULT

    @Volatile
    private var lastFetchMonoMs: Long = 0L

    fun isMotionSensorType(type: Int): Boolean = type in BLOCKED_MOTION_TYPES

    internal fun parseModeForPackage(raw: String?, pkg: String): PermMode {
        if (raw.isNullOrBlank() || pkg.isBlank()) return PermMode.DEFAULT
        val prefix = "$pkg:"
        raw.split(';').forEach { token ->
            val trimmed = token.trim()
            if (trimmed.startsWith(prefix)) {
                val wire = trimmed.substring(prefix.length)
                return PermMode.fromWire(wire)
            }
        }
        return PermMode.DEFAULT
    }

    fun install(lpparam: XC_LoadPackage.LoadPackageParam) {
        val pkg = lpparam.packageName
        if (pkg.isNullOrBlank()) return
        if (!installed.compareAndSet(false, true)) return

        runCatching {
            val sensorMgrCls = XposedHelpers.findClass(
                "android.hardware.SystemSensorManager",
                lpparam.classLoader
            )

            val sensorHook = object : XC_MethodHook() {
                override fun beforeHookedMethod(param: MethodHookParam) {
                    try {
                        val sensor = param.args?.firstOrNull { it is Sensor } as? Sensor ?: return
                        if (!isMotionSensorType(sensor.type)) return

                        val mode = resolveMode(param.thisObject, pkg)
                        val action: String?
                        val fakeReturn: Boolean?
                        when (mode) {
                            PermMode.IGNORE -> {
                                action = "IGNORE"
                                fakeReturn = true
                            }
                            PermMode.DENY -> {
                                action = "DENY"
                                fakeReturn = false
                            }
                            PermMode.FOREGROUND -> {
                                if (isAppInForeground()) {
                                    action = null
                                    fakeReturn = null
                                } else {
                                    action = "FG_BLOCK"
                                    fakeReturn = true
                                }
                            }
                            PermMode.ALLOW, PermMode.DEFAULT -> {
                                action = null
                                fakeReturn = null
                            }
                        }

                        if (action != null && fakeReturn != null) {
                            param.result = fakeReturn
                            val detail = sensor.stringType?.takeIf { it.isNotBlank() }
                                ?: "type_${sensor.type}"
                            logThrottled(pkg, action, detail)
                        }
                    } catch (_: Throwable) {
                    }
                }
            }

            XposedBridge.hookAllMethods(sensorMgrCls, "registerListenerImpl", sensorHook)
            XposedBridge.hookAllMethods(sensorMgrCls, "requestTriggerSensorImpl", sensorHook)
        }.onFailure {
            installed.set(false)
        }
    }

    private fun resolveMode(sensorManagerObj: Any?, pkg: String): PermMode {
        val now = SystemClock.elapsedRealtime()
        if (now - lastFetchMonoMs < CACHE_TTL_MS) {
            return cachedMode
        }
        lastFetchMonoMs = now

        val ctx = extractContext(sensorManagerObj) ?: return cachedMode
        val raw = runCatching {
            Settings.Global.getString(ctx.contentResolver, PolicyStore.MOTION_GLOBAL_KEY)
        }.getOrNull()
        val parsed = parseModeForPackage(raw, pkg)
        cachedMode = parsed
        return parsed
    }

    private fun extractContext(sensorManagerObj: Any?): Context? {
        if (sensorManagerObj != null) {
            val fromField = runCatching {
                XposedHelpers.getObjectField(sensorManagerObj, "mContext") as? Context
            }.getOrNull()
            if (fromField != null) return fromField
        }
        return runCatching {
            XposedHelpers.callStaticMethod(
                Class.forName("android.app.ActivityThread"),
                "currentApplication"
            ) as? Context
        }.getOrNull()
    }

    private fun isAppInForeground(): Boolean {
        return try {
            val info = ActivityManager.RunningAppProcessInfo()
            ActivityManager.getMyMemoryState(info)
            info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_FOREGROUND
        } catch (_: Throwable) {
            true
        }
    }

    private fun logThrottled(pkg: String, action: String, detail: String) {
        try {
            val nowMono = SystemClock.elapsedRealtime()
            val key = "$action|$detail"
            val last = logThrottle[key]
            if (last != null && nowMono - last < LOG_THROTTLE_MS) return
            logThrottle[key] = nowMono
            if (logThrottle.size > 64) {
                val cutoff = nowMono - LOG_THROTTLE_MS * 2
                logThrottle.entries.removeIf { it.value < cutoff }
            }
            val ts = System.currentTimeMillis()
            Log.i(LOG_TAG, "$ts|$pkg|MOTION_SENSORS|$action|$detail")
        } catch (_: Throwable) {
        }
    }
}
