package com.permguard.app.root

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.os.Process
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import java.io.File

enum class ScopeCheckState {
    IN_SCOPE,
    MISSING,
    UNKNOWN
}

data class XposedScopeStatus(
    val canInspect: Boolean = false,
    val cliAvailable: Boolean = false,
    val packages: Set<String> = emptySet()
) {
    fun contains(pkg: String): Boolean = pkg in packages

    fun stateFor(pkg: String): ScopeCheckState = when {
        !canInspect -> ScopeCheckState.UNKNOWN
        pkg in packages -> ScopeCheckState.IN_SCOPE
        else -> ScopeCheckState.MISSING
    }
}

/**
 * Inspects and updates the real LSPosed/Vector module scope under Root:
 * 1. Vector / CLI-enabled LSPosed: `/data/adb/lspd/cli scope ls --json` (also supports `scope add`).
 * 2. Standard LSPosed / JingMatrix / LSPosed_mod: copies `/data/adb/lspd/config/modules_config.db`
 *    (plus WAL/SHM/journal sidecars if present) to an app-private temp file via Root, queries the
 *    `modules` + `scope` tables read-only with Android's built-in SQLiteDatabase, then deletes it.
 * 3. Non-Root or unknown managers: returns `canInspect = false` (`ScopeCheckState.UNKNOWN`) so UI
 *    never falsely claims a user-checked app is missing scope.
 */
object XposedScopeController {

    private const val CLI_PATH = "/data/adb/lspd/cli"
    private const val DB_PATH = "/data/adb/lspd/config/modules_config.db"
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
                if (pkg.isNotEmpty() && pkg != "system" && pkg != "android") {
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
            if (token.isNotEmpty() && token != "system" && token != "android" && SAFE_PKG_REGEX.matches(token)) {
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
        val safeModule = modulePkg.trim()
        if (safeModule.isEmpty() || !SAFE_PKG_REGEX.matches(safeModule)) return null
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
        val base = "$CLI_PATH scope add $safeModule $args"
        if (!forceStop) return base
        val stops = safePkgs.joinToString(" && ") { "(am force-stop $it 2>/dev/null || true)" }
        return "$base && $stops"
    }

    suspend fun readScope(
        context: Context? = null,
        modulePkg: String = MODULE_PKG
    ): XposedScopeStatus {
        if (PrivilegedShell.resolveActiveBackend() != ActiveBackend.ROOT) {
            return XposedScopeStatus(canInspect = false, cliAvailable = false)
        }
        val safeModule = modulePkg.trim()
        if (safeModule.isEmpty() || !SAFE_PKG_REGEX.matches(safeModule)) {
            return XposedScopeStatus(canInspect = false, cliAvailable = false)
        }

        // 1. Prefer Vector / LSPosed CLI when present
        val cliCheck = RootShell.execRootOnly(
            "if [ -x $CLI_PATH ]; then $CLI_PATH scope ls --json $safeModule 2>/dev/null || $CLI_PATH scope ls $safeModule 2>/dev/null; else echo '__NO_CLI__'; fi",
            timeoutSec = 8
        )
        if (cliCheck.isSuccess && !cliCheck.stdout.contains("__NO_CLI__")) {
            val out = cliCheck.stdout.trim()
            val pkgs = parseScopeJson(out) ?: parseScopeTable(out)
            return XposedScopeStatus(canInspect = true, cliAvailable = true, packages = pkgs)
        }

        // 2. Fallback for standard LSPosed / JingMatrix / LSPosed_mod: read modules_config.db directly
        if (context != null) {
            val dbPkgs = readScopeFromSqliteDb(context, modulePkg)
            if (dbPkgs != null) {
                return XposedScopeStatus(canInspect = true, cliAvailable = false, packages = dbPkgs)
            }
        }

        return XposedScopeStatus(canInspect = false, cliAvailable = false)
    }

    private suspend fun readScopeFromSqliteDb(context: Context, modulePkg: String): Set<String>? =
        withContext(Dispatchers.IO) {
            val cacheDir = context.applicationContext.cacheDir
            val probeBase = runCatching {
                File.createTempFile("lspd_scope_", ".db", cacheDir)
            }.getOrElse { return@withContext null }
            val sidecars = listOf("", "-wal", "-shm", "-journal")
            val probePath = probeBase.absolutePath
            val uid = Process.myUid()
            try {
                val copyCmd = """
                    if [ ! -f $DB_PATH ]; then echo '__NO_DB__'; exit 0; fi
                    CTX=$(stat -c %C '${cacheDir.absolutePath}' 2>/dev/null || true)
                    rm -f '$probePath' '${probePath}-wal' '${probePath}-shm' '${probePath}-journal' 2>/dev/null || true
                    cp '$DB_PATH' '$probePath' && \
                    ( [ -f '${DB_PATH}-wal' ] && cp '${DB_PATH}-wal' '${probePath}-wal' || true ) && \
                    ( [ -f '${DB_PATH}-shm' ] && cp '${DB_PATH}-shm' '${probePath}-shm' || true ) && \
                    ( [ -f '${DB_PATH}-journal' ] && cp '${DB_PATH}-journal' '${probePath}-journal' || true ) && \
                    chown $uid:$uid '$probePath' '${probePath}-wal' '${probePath}-shm' '${probePath}-journal' 2>/dev/null || true
                    chmod 600 '$probePath' '${probePath}-wal' '${probePath}-shm' '${probePath}-journal' 2>/dev/null || true
                    if [ -n "${'$'}CTX" ]; then chcon "${'$'}CTX" '$probePath' '${probePath}-wal' '${probePath}-shm' '${probePath}-journal' 2>/dev/null || true; fi
                    echo '__OK__'
                """.trimIndent()
                val res = RootShell.execRootOnly(copyCmd, timeoutSec = 8)
                if (!res.isSuccess || !res.stdout.contains("__OK__") || !probeBase.isFile) {
                    return@withContext null
                }

                val out = LinkedHashSet<String>()
                // Open private temp copy READWRITE so SQLite can recover WAL sidecars cleanly, then enforce query_only.
                SQLiteDatabase.openDatabase(probePath, null, SQLiteDatabase.OPEN_READWRITE).use { db ->
                    runCatching { db.rawQuery("PRAGMA query_only = ON", null).use { } }
                    val sql = """
                        SELECT s.app_pkg_name
                        FROM modules m
                        JOIN scope s ON m.mid = s.mid
                        WHERE m.module_pkg_name = ? AND s.user_id = 0
                    """.trimIndent()
                    db.rawQuery(sql, arrayOf(modulePkg)).use { cursor ->
                        while (cursor.moveToNext()) {
                            val pkg = cursor.getString(0)?.trim().orEmpty()
                            if (pkg.isNotEmpty() && pkg != "system" && pkg != "android") {
                                out.add(pkg)
                            }
                        }
                    }
                }
                out
            } catch (_: Throwable) {
                null
            } finally {
                sidecars.forEach { suffix ->
                    runCatching { File("${probePath}$suffix").delete() }
                }
            }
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
