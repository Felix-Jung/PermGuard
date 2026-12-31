package com.permguard.app.data

import android.content.Context
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermConfig
import com.permguard.app.model.PermMode
import com.permguard.app.model.PermTemplate
import com.permguard.app.model.SystemPaths
import com.permguard.app.root.RootShell
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

object PolicyStore {

    /** Legacy world-readable Settings.Global keys from <= v1.3.1; now only deleted on sync. */
    private const val LEGACY_MOTION_KEY = "permguard_motion_conf"
    private const val LEGACY_TRACKER_KEY = "permguard_tracker_conf"
    private const val LEGACY_TRACKER_VER_KEY = "permguard_tracker_ver"

    @Volatile
    private var legacyGlobalKeysCleaned = false

    private val ANDROID_ID_HEX_REGEX = Regex("^[0-9a-fA-F]{16}$")

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = false
    }

    private val prettyJson = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        prettyPrint = true
    }

    private fun configFile(context: Context): File = File(context.applicationContext.filesDir, "permguard_config.json")

    /**
     * Loads saved config, returning `null` when the file is missing or unreadable (e.g. Direct Boot
     * or transient IO error) so background receivers never overwrite `policy.json` with empty defaults.
     */
    fun loadConfigSafely(context: Context): PermConfig? {
        return try {
            val file = configFile(context)
            if (!file.isFile) return null
            val raw = file.readText(Charsets.UTF_8)
            if (raw.isBlank()) return null
            json.decodeFromString<PermConfig>(raw)
        } catch (_: Throwable) {
            null
        }
    }

    fun loadConfig(context: Context): PermConfig {
        return loadConfigSafely(context) ?: PermConfig()
    }

    fun saveConfig(context: Context, config: PermConfig): PermConfig {
        // Clean out DEFAULT entries and empty package maps so policy stays compact
        val cleanedApps = LinkedHashMap<String, Map<String, PermMode>>()
        config.appRules.forEach { (pkg, ops) ->
            val filtered = ops.filterValues { it != PermMode.DEFAULT }
            if (filtered.isNotEmpty()) {
                cleanedApps[pkg] = filtered
            }
        }
        val cleanedCustomIds = LinkedHashMap<String, String>()
        config.customAndroidIds.forEach { (pkg, rawId) ->
            val p = pkg.trim()
            val id = rawId.trim()
            if (p.isNotEmpty() && ANDROID_ID_HEX_REGEX.matches(id)) {
                cleanedCustomIds[p] = id.lowercase()
            }
        }
        val cleaned = config.copy(
            appRules = cleanedApps,
            fakeLocationPackages = config.fakeLocationPackages.filterTo(LinkedHashSet()) { it.isNotBlank() },
            spoofAndroidIdPackages = config.spoofAndroidIdPackages.filterTo(LinkedHashSet()) { it.isNotBlank() },
            customAndroidIds = cleanedCustomIds,
            blockedWifiPackages = config.blockedWifiPackages.filterTo(LinkedHashSet()) { it.isNotBlank() },
            blockedMobilePackages = config.blockedMobilePackages.filterTo(LinkedHashSet()) { it.isNotBlank() },
            whitelistPackages = config.whitelistPackages.mapNotNull { it.trim().takeIf(String::isNotEmpty) }.toCollection(LinkedHashSet()),
            statsRetentionDays = config.statsRetentionDays.coerceIn(7, 30),
            trackerBlockEnabledPackages = config.trackerBlockEnabledPackages.filterTo(LinkedHashSet()) { it.isNotBlank() },
            trackerBlockedDomains = config.trackerBlockedDomains.entries
                .mapNotNull { (pkg, domains) ->
                    val cleanedSet = domains.mapNotNull { it.trim().lowercase().takeIf(String::isNotEmpty) }.toCollection(LinkedHashSet())
                    if (pkg.isBlank() || cleanedSet.isEmpty()) null else pkg.trim() to cleanedSet
                }.toMap(LinkedHashMap()),
            trackerAllowedDomains = config.trackerAllowedDomains.entries
                .mapNotNull { (pkg, domains) ->
                    val cleanedSet = domains.mapNotNull { it.trim().lowercase().takeIf(String::isNotEmpty) }.toCollection(LinkedHashSet())
                    if (pkg.isBlank() || cleanedSet.isEmpty()) null else pkg.trim() to cleanedSet
                }.toMap(LinkedHashMap())
        )
        val encoded = json.encodeToString(cleaned)
        val target = configFile(context)
        val tmp = File(target.parentFile, "${target.name}.tmp")
        tmp.writeText(encoded, Charsets.UTF_8)
        if (!tmp.renameTo(target)) {
            target.writeText(encoded, Charsets.UTF_8)
            tmp.delete()
        }
        return cleaned
    }

    fun isBuiltInTemplateId(id: String): Boolean {
        return PermCatalog.BUILT_IN_TEMPLATES.any { it.id == id }
    }

    fun isBuiltInModified(config: PermConfig, id: String): Boolean {
        return isBuiltInTemplateId(id) && config.customTemplates.any { it.id == id }
    }

    fun allTemplates(config: PermConfig): List<PermTemplate> {
        val customById = config.customTemplates.associateBy { it.id }
        val builtIns = PermCatalog.BUILT_IN_TEMPLATES.map { b ->
            customById[b.id]?.copy(builtIn = true) ?: b
        }
        val extraCustom = config.customTemplates
            .filterNot { isBuiltInTemplateId(it.id) }
            .map { it.copy(builtIn = false) }
        return builtIns + extraCustom
    }

    fun findTemplate(config: PermConfig, id: String): PermTemplate? {
        return allTemplates(config).firstOrNull { it.id == id }
    }

    fun exportConfigJson(config: PermConfig): String = prettyJson.encodeToString(config)

    fun importConfigJson(context: Context, raw: String): Result<PermConfig> {
        return try {
            val decoded = json.decodeFromString<PermConfig>(raw.trim())
            Result.success(saveConfig(context, decoded))
        } catch (t: Throwable) {
            Result.failure(t)
        }
    }

    /**
     * Builds the compact JSON consumed directly by system_server's PolicyEngine
     * using Android's built-in org.json parser (zero external overhead in system_server).
     */
    fun buildSystemPolicyJson(config: PermConfig): String {
        val root = JSONObject()
        root.put("version", config.version)
        root.put("updatedMs", System.currentTimeMillis())
        root.put("logAll", config.logAllAccess)
        root.put("autoApplyNewApps", config.autoApplyNewApps)
        root.put("autoRuleEnabledSinceMs", config.autoRuleEnabledSinceMs)
        root.put("strictBackgroundMode", config.strictBackgroundMode)
        root.put("fakeLocationEnabled", config.fakeLocationEnabled)
        root.put("fakeLatitude", config.fakeLatitude)
        root.put("fakeLongitude", config.fakeLongitude)
        root.put("fakeLocationPackages", JSONArray(config.fakeLocationPackages.filter { it.isNotBlank() }.sorted()))
        root.put("spoofAndroidIdPackages", JSONArray(config.spoofAndroidIdPackages.filter { it.isNotBlank() }.sorted()))

        val customIdsObj = JSONObject()
        config.customAndroidIds.forEach { (pkg, rawId) ->
            val p = pkg.trim()
            val id = rawId.trim()
            if (p.isNotEmpty() && ANDROID_ID_HEX_REGEX.matches(id)) {
                customIdsObj.put(p, id.lowercase())
            }
        }
        root.put("customAndroidIds", customIdsObj)

        val autoRulesObj = JSONObject()
        if (config.autoApplyNewApps) {
            val tpl = findTemplate(config, config.autoTemplateId)
            tpl?.rules?.forEach { (op, mode) ->
                if (mode != PermMode.DEFAULT) {
                    autoRulesObj.put(op, mode.wire)
                }
            }
        }
        root.put("autoRules", autoRulesObj)

        val appsObj = JSONObject()
        config.appRules.forEach { (pkg, rules) ->
            val pkgObj = JSONObject()
            rules.forEach { (op, mode) ->
                if (mode != PermMode.DEFAULT) {
                    pkgObj.put(op, mode.wire)
                }
            }
            if (pkgObj.length() > 0) {
                appsObj.put(pkg, pkgObj)
            }
        }
        root.put("apps", appsObj)

        val trackerObj = JSONObject()
        val trackerPkgs = (config.trackerBlockEnabledPackages + config.trackerBlockedDomains.keys + config.trackerAllowedDomains.keys)
            .filter { it.isNotBlank() }
            .sorted()
        trackerPkgs.forEach { pkg ->
            val blocked = config.trackerBlockedDomains[pkg].orEmpty().filter { it.isNotBlank() }.sorted()
            val allowed = config.trackerAllowedDomains[pkg].orEmpty().filter { it.isNotBlank() }.sorted()
            val enabled = pkg in config.trackerBlockEnabledPackages && blocked.isNotEmpty()
            if (!enabled && blocked.isEmpty() && allowed.isEmpty()) return@forEach
            val obj = JSONObject()
            obj.put("e", enabled)
            if (blocked.isNotEmpty()) obj.put("b", JSONArray(blocked))
            if (allowed.isNotEmpty()) obj.put("a", JSONArray(allowed))
            trackerObj.put(pkg, obj)
        }
        root.put("trackerRules", trackerObj)
        return root.toString()
    }

    /**
     * Atomically syncs policy.json to /data/system/permguard/policy.json via Root.
     * system_server hot-reloads it, and hooked app processes fetch ONLY their own
     * motion/tracker rules through the SettingsProvider call() channel (see HookPolicyClient),
     * so no rule data is ever exposed through world-readable Settings tables.
     */
    suspend fun syncToSystemServer(config: PermConfig): Boolean {
        val payloadBytes = buildSystemPolicyJson(config).toByteArray(Charsets.UTF_8)
        val tmpPath = "${SystemPaths.POLICY_FILE}.tmp"
        val cmd = """
            CTX=$(stat -c %C /data/system 2>/dev/null || true)
            mkdir -p ${SystemPaths.BASE_DIR} && \
            chown 1000:1000 ${SystemPaths.BASE_DIR} 2>/dev/null || true; \
            chmod 755 ${SystemPaths.BASE_DIR} && \
            ( [ -n "${'$'}CTX" ] && chcon "${'$'}CTX" ${SystemPaths.BASE_DIR} 2>/dev/null || restorecon ${SystemPaths.BASE_DIR} 2>/dev/null || true ); \
            cat > $tmpPath && \
            chown 1000:1000 $tmpPath 2>/dev/null || true; \
            chmod 644 $tmpPath && \
            ( [ -n "${'$'}CTX" ] && chcon "${'$'}CTX" $tmpPath 2>/dev/null || restorecon $tmpPath 2>/dev/null || true ); \
            mv -f $tmpPath ${SystemPaths.POLICY_FILE}
        """.trimIndent()
        val ok = RootShell.execRootOnlyWithStdin(cmd, payloadBytes, timeoutSec = 10).isSuccess
        if (ok && !legacyGlobalKeysCleaned) {
            legacyGlobalKeysCleaned = true
            RootShell.execRootOnly(
                "settings delete global $LEGACY_MOTION_KEY >/dev/null 2>&1; " +
                    "settings delete global $LEGACY_TRACKER_KEY >/dev/null 2>&1; " +
                    "settings delete global $LEGACY_TRACKER_VER_KEY >/dev/null 2>&1; true",
                timeoutSec = 10
            )
        }
        return ok
    }
}
