package com.permguard.app.root

import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermConfig
import com.permguard.app.model.PermMode
import com.permguard.app.model.PermSpec

object AppOpsController {

    private val RESTRICTED_MODES = setOf(PermMode.IGNORE, PermMode.DENY, PermMode.FOREGROUND)

    private fun sanitizePkg(pkg: String): String = pkg.replace(Regex("[^a-zA-Z0-9._-]"), "")
    private fun sanitizeOp(op: String): String = op.replace(Regex("[^A-Z0-9_]"), "")
    private fun sanitizePerm(perm: String): String = perm.replace(Regex("[^a-zA-Z0-9._]"), "")

    /**
     * Queries all non-default AppOps for a package in a single fast `cmd appops get` call.
     */
    suspend fun queryAppOps(pkg: String): Map<String, Pair<PermMode, String>> {
        val safePkg = sanitizePkg(pkg)
        if (safePkg.isEmpty()) return emptyMap()

        val res = PrivilegedShell.exec("cmd appops get --user 0 $safePkg 2>/dev/null", timeoutSec = 10)
        if (!res.isSuccess || res.stdout.isBlank()) return emptyMap()

        val uidModes = HashMap<String, PermMode>()
        val pkgModes = HashMap<String, PermMode>()

        res.stdout.lineSequence().forEach { rawLine ->
            val line = rawLine.trim()
            if (line.isEmpty() || line.startsWith("No operations")) return@forEach

            val isUidLine = line.startsWith("Uid mode:")
            val body = if (isUidLine) line.removePrefix("Uid mode:").trim() else line
            val colonIdx = body.indexOf(':')
            if (colonIdx <= 0) return@forEach

            val rawOp = body.substring(0, colonIdx).trim()
            val rest = body.substring(colonIdx + 1).trim()
            val rawMode = rest.substringBefore(';').substringBefore(' ').trim().lowercase()
            if (rawMode.isEmpty()) return@forEach

            val canonicalOp = PermCatalog.normalizeOpName(rawOp)
            if (canonicalOp.isEmpty()) return@forEach

            val parsedMode = PermMode.fromWire(rawMode)
            if (isUidLine) {
                uidModes[canonicalOp] = parsedMode
            } else {
                pkgModes[canonicalOp] = parsedMode
            }
        }

        val combined = HashMap<String, Pair<PermMode, String>>()
        val allOps = uidModes.keys + pkgModes.keys
        for (op in allOps) {
            val u = uidModes[op]
            val p = pkgModes[op]
            val effective = when {
                u == PermMode.DENY || p == PermMode.DENY -> PermMode.DENY
                u == PermMode.IGNORE || p == PermMode.IGNORE -> PermMode.IGNORE
                u == PermMode.FOREGROUND || p == PermMode.FOREGROUND -> PermMode.FOREGROUND
                u == PermMode.ALLOW -> PermMode.ALLOW
                p == PermMode.ALLOW -> PermMode.ALLOW
                else -> PermMode.DEFAULT
            }
            val rawSummary = buildString {
                if (u != null) append("uid=").append(u.wire)
                if (u != null && p != null) append(", ")
                if (p != null) append("pkg=").append(p.wire)
            }.ifEmpty { effective.wire }

            combined[op] = effective to rawSummary
        }
        return combined
    }

    /**
     * Generates shell commands to enforce one permission rule under Thanox-style two-layer semantics:
     * - Layer 1 (Runtime Permission `pm grant/revoke`): NEVER auto-granted by rules or templates.
     * - Layer 2 (AppOps + system_server hook): acts as an enforcement ceiling on already-granted
     *   runtime permissions and on all non-runtime AppOps.
     */
    private fun buildRuleCommands(
        safePkg: String,
        spec: PermSpec,
        mode: PermMode,
        isRuntimeGranted: Boolean,
        motionPrecisionOnly: Boolean = false,
        swallowRevokeError: Boolean = false
    ): String {
        if (safePkg.isEmpty()) return ""
        val op = sanitizeOp(spec.op)
        val perm = spec.androidPermission?.let { sanitizePerm(it) }

        if (spec.op == "MOTION_SENSORS") {
            if (motionPrecisionOnly) {
                return "cmd sensorservice reset-uid-state $safePkg 2>/dev/null || true"
            }
            return when (mode) {
                PermMode.IGNORE, PermMode.DENY ->
                    "cmd sensorservice set-uid-state $safePkg idle 2>/dev/null || true"
                PermMode.ALLOW, PermMode.DEFAULT, PermMode.FOREGROUND ->
                    "cmd sensorservice reset-uid-state $safePkg 2>/dev/null || true"
            }
        }

        if (spec.isVirtualHookOnly) {
            // Best-effort MIUI/HyperOS custom op 10022 (GET_INSTALLED_APPS); AOSP relies on system_server hook
            val miuiMode = when (mode) {
                PermMode.IGNORE, PermMode.FOREGROUND -> "ignore"
                PermMode.DENY -> "deny"
                PermMode.ALLOW -> "allow"
                PermMode.DEFAULT -> "default"
            }
            return "cmd appops set --user 0 $safePkg 10022 $miuiMode 2>/dev/null || true"
        }

        if (!spec.isRuntimePermission) {
            val wire = mode.wire
            return buildString {
                appendLine("cmd appops set --user 0 --uid $safePkg $op $wire 2>/dev/null || true")
                append("cmd appops set --user 0 $safePkg $op $wire 2>/dev/null || true")
            }
        }

        // Runtime permissions: strict two-layer enforcement (NEVER call pm grant here)
        return when (mode) {
            PermMode.DENY -> buildString {
                appendLine("cmd appops set --user 0 --uid $safePkg $op deny 2>/dev/null || true")
                appendLine("cmd appops set --user 0 $safePkg $op deny 2>/dev/null || true")
                if (perm != null) {
                    if (swallowRevokeError) {
                        append("pm revoke --user 0 $safePkg $perm 2>/dev/null || true")
                    } else {
                        append("pm revoke --user 0 $safePkg $perm")
                    }
                }
            }.trimEnd()

            PermMode.ALLOW, PermMode.FOREGROUND, PermMode.IGNORE -> {
                if (isRuntimeGranted) {
                    val wire = mode.wire
                    buildString {
                        appendLine("cmd appops set --user 0 --uid $safePkg $op $wire 2>/dev/null || true")
                        append("cmd appops set --user 0 $safePkg $op $wire 2>/dev/null || true")
                    }
                } else {
                    // Leave runtime permission ungranted and native UID AppOp untouched so Android
                    // still prompts normally; system_server policy.json enforces once user taps Allow.
                    ""
                }
            }

            PermMode.DEFAULT -> {
                if (isRuntimeGranted) {
                    buildString {
                        appendLine("cmd appops set --user 0 --uid $safePkg $op allow 2>/dev/null || true")
                        append("cmd appops set --user 0 $safePkg $op default 2>/dev/null || true")
                    }
                } else {
                    "cmd appops set --user 0 $safePkg $op default 2>/dev/null || true"
                }
            }
        }
    }

    internal fun buildRuleCommandsForTest(
        pkg: String,
        spec: PermSpec,
        mode: PermMode,
        isRuntimeGranted: Boolean = false,
        motionPrecisionOnly: Boolean = false,
        swallowRevokeError: Boolean = false
    ): String {
        return buildRuleCommands(sanitizePkg(pkg), spec, mode, isRuntimeGranted, motionPrecisionOnly, swallowRevokeError)
    }

    suspend fun applyMode(
        pkg: String,
        spec: PermSpec,
        mode: PermMode,
        isRuntimeGranted: Boolean = false,
        motionPrecisionOnly: Boolean = false
    ): ShellResult {
        val safePkg = sanitizePkg(pkg)
        if (safePkg.isEmpty()) return ShellResult(-1, "", "Invalid package name")
        val cmd = buildRuleCommands(safePkg, spec, mode, isRuntimeGranted, motionPrecisionOnly, swallowRevokeError = false)
        if (cmd.isBlank()) return ShellResult(0, "", "")
        return PrivilegedShell.exec(cmd, timeoutSec = 10)
    }

    /**
     * Applies multiple permission rules to a package in ONE single `su -c` batch call (~80ms).
     */
    suspend fun applyRulesBatch(
        pkg: String,
        rules: Map<String, PermMode>,
        grantedPermissions: Set<String> = emptySet(),
        motionPrecisionOnly: Boolean = false
    ): ShellResult {
        val safePkg = sanitizePkg(pkg)
        if (safePkg.isEmpty() || rules.isEmpty()) return ShellResult(0, "", "")
        val script = buildString {
            rules.forEach { (op, mode) ->
                val spec = PermCatalog.BY_OP[op] ?: return@forEach
                val isGranted = spec.isRuntimePermission &&
                    spec.androidPermission != null &&
                    spec.androidPermission in grantedPermissions
                val cmd = buildRuleCommands(safePkg, spec, mode, isGranted, motionPrecisionOnly, swallowRevokeError = true)
                if (cmd.isNotBlank()) {
                    appendLine(cmd)
                }
            }
        }.trim()
        if (script.isEmpty()) return ShellResult(0, "", "")
        return PrivilegedShell.exec(script, timeoutSec = 20)
    }

    /**
     * Applies a single permission mode to multiple packages in chunked `su -c` batch calls
     * for fast By-Permission bulk toggling without exceeding shell argument limits.
     */
    suspend fun applyModeToMultiplePackages(
        pkgs: List<String>,
        spec: PermSpec,
        mode: PermMode,
        grantedPackages: Set<String> = emptySet(),
        motionPrecisionOnly: Boolean = false
    ): ShellResult {
        val safePkgs = pkgs.map { sanitizePkg(it) }.filter { it.isNotEmpty() }.distinct()
        if (safePkgs.isEmpty()) return ShellResult(0, "", "")

        var lastResult = ShellResult(0, "", "")
        safePkgs.chunked(40).forEach { chunk ->
            val script = buildString {
                chunk.forEach { safePkg ->
                    val isGranted = spec.isRuntimePermission && safePkg in grantedPackages
                    val cmd = buildRuleCommands(safePkg, spec, mode, isGranted, motionPrecisionOnly, swallowRevokeError = true)
                    if (cmd.isNotBlank()) {
                        appendLine(cmd)
                    }
                }
            }.trim()
            if (script.isNotEmpty()) {
                lastResult = PrivilegedShell.exec(script, timeoutSec = 30)
            }
        }
        return lastResult
    }

    /**
     * Re-applies sensorservice uid states for all configured MOTION_SENSORS rules in batched shell calls.
     * Used on boot and when toggling `motionSensorPrecisionOnly`.
     */
    suspend fun syncAllMotionSensorStates(config: PermConfig): ShellResult {
        val spec = PermCatalog.BY_OP["MOTION_SENSORS"] ?: return ShellResult(0, "", "")
        val entries = config.appRules.mapNotNull { (pkg, rules) ->
            val mode = rules["MOTION_SENSORS"] ?: return@mapNotNull null
            val safePkg = sanitizePkg(pkg)
            if (safePkg.isEmpty()) null else safePkg to mode
        }
        if (entries.isEmpty()) return ShellResult(0, "", "")

        var lastResult = ShellResult(0, "", "")
        entries.chunked(40).forEach { chunk ->
            val script = buildString {
                chunk.forEach { (safePkg, mode) ->
                    val cmd = buildRuleCommands(
                        safePkg = safePkg,
                        spec = spec,
                        mode = mode,
                        isRuntimeGranted = false,
                        motionPrecisionOnly = config.motionSensorPrecisionOnly
                    )
                    if (cmd.isNotBlank()) {
                        appendLine(cmd)
                    }
                }
            }.trim()
            if (script.isNotEmpty()) {
                lastResult = PrivilegedShell.exec(script, timeoutSec = 30)
            }
        }
        return lastResult
    }

    /**
     * Explicit single-app action: fake-grants a runtime permission and locks AppOps to IGNORE
     * so the app never prompts while silently receiving empty data.
     */
    suspend fun grantFakeIgnore(pkg: String, spec: PermSpec): ShellResult {
        val safePkg = sanitizePkg(pkg)
        if (safePkg.isEmpty()) return ShellResult(-1, "", "Invalid package name")
        val op = sanitizeOp(spec.op)
        val perm = spec.androidPermission?.let { sanitizePerm(it) }
        val script = buildString {
            if (spec.isRuntimePermission && perm != null) {
                appendLine("pm grant --user 0 $safePkg $perm 2>/dev/null || true")
            }
            if (spec.isVirtualHookOnly) {
                append("cmd appops set --user 0 $safePkg 10022 ignore 2>/dev/null || true")
            } else {
                appendLine("cmd appops set --user 0 --uid $safePkg $op ignore 2>/dev/null || true")
                append("cmd appops set --user 0 $safePkg $op ignore 2>/dev/null || true")
            }
        }.trim()
        if (script.isEmpty()) return ShellResult(0, "", "")
        return PrivilegedShell.exec(script, timeoutSec = 10)
    }

    /**
     * Explicit single-app action: revokes the Android runtime permission via `pm revoke`.
     */
    suspend fun revokeRuntimePermission(pkg: String, spec: PermSpec): ShellResult {
        val safePkg = sanitizePkg(pkg)
        if (safePkg.isEmpty()) return ShellResult(-1, "", "Invalid package name")
        val perm = spec.androidPermission?.let { sanitizePerm(it) }
        if (!spec.isRuntimePermission || perm.isNullOrEmpty()) {
            return ShellResult(0, "", "")
        }
        return PrivilegedShell.exec("pm revoke --user 0 $safePkg $perm", timeoutSec = 10)
    }

    suspend fun resetAppOps(pkg: String): ShellResult {
        val safePkg = sanitizePkg(pkg)
        if (safePkg.isEmpty()) return ShellResult(-1, "", "Invalid package name")
        val cmd = buildString {
            appendLine("cmd appops reset --user 0 $safePkg 2>/dev/null || true")
            append("cmd sensorservice reset-uid-state $safePkg 2>/dev/null || true")
        }
        return PrivilegedShell.exec(cmd, timeoutSec = 10)
    }
}
