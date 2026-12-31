package com.permguard.app.root

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull

data class XposedScopeStatus(
    val cliAvailable: Boolean = false,
    val packages: Set<String> = emptySet()
) {
    fun contains(pkg: String): Boolean = pkg in packages
}

/**
 * Inspects and updates the real LSPosed/Vector module scope via `/data/adb/lspd/cli` under Root.
 * Lets PermGuard truthfully display whether per-app hooks (tracker blocker / motion sensor)
 * are actually injected into the target app rather than guessing from config alone.
 */
object XposedScopeController {

    private const val CLI_PATH = "/data/adb/lspd/cli"
    const val MODULE_PKG = "com.permguard.app"
    private val SAFE_PKG_REGEX = Regex("^[a-zA-Z0-9._-]+$")
    private val jsonParser = Json { ignoreUnknownKeys = true }

    internal fun parseScopeJson(raw: String): Set<String>? {
        val trimmed = raw.trim()
        if (!trimmed.startsWith("{")) return null
        return try {
            val root = jsonParser.parseToJsonElement(trimmed) as? JsonObject ?: return null
            val arr = root["data"] as? JsonArray ?: return emptySet()
            val out = LinkedHashSet<String>()
            for (elem in arr) {
                val obj = elem as? JsonObject ?: continue
                val pkg = (obj["APP_PACKAGE"] as? JsonPrimitive)?.contentOrNull?.trim().orEmpty()
                if (pkg.isNotEmpty() && pkg != "system") {
                    out.add(pkg)
                }
            }
            out
        } catch (_: Throwable) {
            null
        }
    }

    internal fun parseScopeTable(raw: String): Set<String> {
        val out = LinkedHashSet<String>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() ||
                trimmed.startsWith("APP_PACKAGE") ||
                trimmed.startsWith("---")
            ) {
                return@forEach
            }
            val token = trimmed.split(Regex("\\s+")).firstOrNull()?.trim().orEmpty()
            if (token.isNotEmpty() && token != "system" && SAFE_PKG_REGEX.matches(token)) {
                out.add(token)
            }
        }
        return out
    }

    internal fun buildAddScopeCommand(
        pkgs: Collection<String>,
        modulePkg: String = MODULE_PKG,
        forceStop: Boolean = true
    ): String? {
        val safePkgs = pkgs.map { it.trim() }
            .filter {
                it.isNotEmpty() &&
                    it != MODULE_PKG &&
                    it != "android" &&
                    it != "com.android.systemui" &&
                    SAFE_PKG_REGEX.matches(it)
            }
            .distinct()
        if (safePkgs.isEmpty()) return null
        val args = safePkgs.joinToString(" ") { "$it/0" }
        val base = "$CLI_PATH scope add $modulePkg $args"
        if (!forceStop) return base
        val stops = safePkgs.joinToString(" && ") { "(am force-stop $it 2>/dev/null || true)" }
        return "$base && $stops"
    }

    suspend fun readScope(modulePkg: String = MODULE_PKG): XposedScopeStatus {
        if (PrivilegedShell.resolveActiveBackend() != ActiveBackend.ROOT) {
            return XposedScopeStatus(cliAvailable = false)
        }
        val check = RootShell.execRootOnly(
            "if [ -x $CLI_PATH ]; then $CLI_PATH scope ls --json $modulePkg 2>/dev/null || $CLI_PATH scope ls $modulePkg 2>/dev/null; else echo '__NO_CLI__'; fi",
            timeoutSec = 8
        )
        if (!check.isSuccess) {
            return XposedScopeStatus(cliAvailable = false)
        }
        val out = check.stdout.trim()
        if (out.contains("__NO_CLI__")) {
            return XposedScopeStatus(cliAvailable = false)
        }
        val pkgs = parseScopeJson(out) ?: parseScopeTable(out)
        return XposedScopeStatus(cliAvailable = true, packages = pkgs)
    }

    suspend fun addPackagesToScope(
        pkgs: Collection<String>,
        modulePkg: String = MODULE_PKG,
        forceStop: Boolean = true
    ): Result<Int> {
        if (PrivilegedShell.resolveActiveBackend() != ActiveBackend.ROOT) {
            return Result.failure(IllegalStateException("需要 Root 权限"))
        }
        val safeCount = pkgs.map { it.trim() }
            .filter {
                it.isNotEmpty() &&
                    it != MODULE_PKG &&
                    it != "android" &&
                    it != "com.android.systemui" &&
                    SAFE_PKG_REGEX.matches(it)
            }
            .distinct()
            .size
        val cmd = buildAddScopeCommand(pkgs, modulePkg, forceStop)
            ?: return Result.failure(IllegalArgumentException("没有可加入作用域的目标应用"))
        val res = RootShell.execRootOnly(cmd, timeoutSec = 15)
        return if (res.isSuccess) {
            Result.success(safeCount)
        } else {
            Result.failure(IllegalStateException("未能写入 LSPosed/Vector 作用域"))
        }
    }
}
