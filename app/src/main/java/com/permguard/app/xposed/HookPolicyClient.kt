package com.permguard.app.xposed

import android.app.AndroidAppHelper
import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import com.permguard.app.model.PermMode
import de.robv.android.xposed.XposedHelpers
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Per-app hook configuration delivered by the system_server SettingsProvider hook.
 * Each caller only ever receives ITS OWN rules (resolved from Binder.getCallingUid()),
 * and nothing is persisted into the world-readable Settings tables.
 */
data class AppHookConf(
    val version: Long = 0L,
    val motionMode: PermMode = PermMode.DEFAULT,
    val trackerEnabled: Boolean = false,
    val trackerBlocked: Set<String> = emptySet(),
    val trackerAllowed: Set<String> = emptySet()
) {
    fun toBundle(): Bundle = Bundle().apply {
        putLong(KEY_VERSION, version)
        putString(KEY_MOTION, motionMode.wire)
        putBoolean(KEY_TRACKER_ON, trackerEnabled)
        putStringArrayList(KEY_BLOCKED, ArrayList(trackerBlocked))
        putStringArrayList(KEY_ALLOWED, ArrayList(trackerAllowed))
    }

    companion object {
        /** Custom SettingsProvider.call() method intercepted inside system_server. */
        const val METHOD = "PERMGUARD_HOOK_CONF"

        private const val KEY_VERSION = "v"
        private const val KEY_MOTION = "m"
        private const val KEY_TRACKER_ON = "te"
        private const val KEY_BLOCKED = "tb"
        private const val KEY_ALLOWED = "ta"

        fun fromBundle(bundle: Bundle?): AppHookConf? {
            if (bundle == null || !bundle.containsKey(KEY_VERSION)) return null
            return AppHookConf(
                version = bundle.getLong(KEY_VERSION, 0L),
                motionMode = PermMode.fromWire(bundle.getString(KEY_MOTION).orEmpty()),
                trackerEnabled = bundle.getBoolean(KEY_TRACKER_ON, false),
                trackerBlocked = bundle.getStringArrayList(KEY_BLOCKED)
                    ?.mapNotNull { it?.trim()?.lowercase()?.takeIf(String::isNotEmpty) }
                    ?.toSet()
                    .orEmpty(),
                trackerAllowed = bundle.getStringArrayList(KEY_ALLOWED)
                    ?.mapNotNull { it?.trim()?.lowercase()?.takeIf(String::isNotEmpty) }
                    ?.toSet()
                    .orEmpty()
            )
        }
    }
}

/**
 * App-process side client with a 2s cache. Queries system_server via
 * `ContentResolver.call("content://settings", PERMGUARD_HOOK_CONF)` which bypasses the
 * client-side Settings NameValueCache, so rule changes hot-reload without reboot.
 *
 * Hardened for multi-process cold start:
 * - Falls back to `ActivityThread.currentActivityThread().getSystemContext()` when
 *   `AndroidAppHelper.currentApplication()` is still null (e.g. SDK ContentProvider.onCreate()).
 * - Single-flight guard prevents concurrent thread stampedes on cache expiry.
 * - Preserves last-known-good cache on transient Binder exceptions instead of resetting to empty.
 */
object HookPolicyClient {

    private const val CACHE_TTL_MS = 2000L
    private const val RETRY_AFTER_ERR_MS = 500L
    private val settingsUri: Uri by lazy { Uri.parse("content://settings") }
    private val inFlight = AtomicBoolean(false)

    @Volatile
    private var cached: AppHookConf = AppHookConf()

    @Volatile
    private var nextFetchAfterMonoMs: Long = 0L

    fun get(ctx: Context?): AppHookConf {
        val now = SystemClock.elapsedRealtime()
        if (nextFetchAfterMonoMs != 0L && now < nextFetchAfterMonoMs) {
            return cached
        }
        val resolver = resolveContentResolver(ctx) ?: return cached
        if (!inFlight.compareAndSet(false, true)) {
            return cached
        }
        return try {
            val bundle = resolver.call(settingsUri, AppHookConf.METHOD, null, null)
            val parsed = AppHookConf.fromBundle(bundle) ?: AppHookConf()
            cached = parsed
            nextFetchAfterMonoMs = now + CACHE_TTL_MS
            parsed
        } catch (_: Throwable) {
            // Transient Binder/IPC error: keep last-known-good policy and retry shortly
            nextFetchAfterMonoMs = now + RETRY_AFTER_ERR_MS
            cached
        } finally {
            inFlight.set(false)
        }
    }

    private fun resolveContentResolver(ctx: Context?): ContentResolver? {
        runCatching { ctx?.contentResolver }.getOrNull()?.let { return it }
        runCatching { AndroidAppHelper.currentApplication()?.contentResolver }.getOrNull()?.let { return it }
        return runCatching {
            val atClass = Class.forName("android.app.ActivityThread")
            val thread = XposedHelpers.callStaticMethod(atClass, "currentActivityThread") ?: return null
            val sysCtx = XposedHelpers.callMethod(thread, "getSystemContext") as? Context
            sysCtx?.contentResolver
        }.getOrNull()
    }
}
