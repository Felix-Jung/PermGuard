package com.permguard.app.xposed

import android.app.AndroidAppHelper
import android.content.Context
import android.net.Uri
import android.os.Bundle
import android.os.SystemClock
import com.permguard.app.model.PermMode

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
 */
object HookPolicyClient {

    private const val CACHE_TTL_MS = 2000L
    private val settingsUri: Uri by lazy { Uri.parse("content://settings") }

    @Volatile
    private var cached: AppHookConf = AppHookConf()

    @Volatile
    private var lastFetchMonoMs: Long = 0L

    fun get(ctx: Context?): AppHookConf {
        val now = SystemClock.elapsedRealtime()
        if (lastFetchMonoMs != 0L && now - lastFetchMonoMs < CACHE_TTL_MS) {
            return cached
        }
        val resolver = runCatching {
            (ctx ?: AndroidAppHelper.currentApplication())?.contentResolver
        }.getOrNull() ?: return cached
        lastFetchMonoMs = now
        val bundle = runCatching { resolver.call(settingsUri, AppHookConf.METHOD, null, null) }.getOrNull()
        val parsed = AppHookConf.fromBundle(bundle) ?: AppHookConf()
        cached = parsed
        return parsed
    }
}
