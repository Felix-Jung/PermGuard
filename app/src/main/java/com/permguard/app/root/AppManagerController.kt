package com.permguard.app.root

/**
 * Freeze / unfreeze / force-stop controller that works identically in BOTH Root and Shizuku modes
 * via [PrivilegedShell]. Strictly protects PermGuard itself and core system packages.
 */
object AppManagerController {

    private const val SELF_PKG = "com.permguard.app"
    private val PROTECTED_TARGETS = setOf(
        SELF_PKG,
        "android",
        "com.android.systemui",
        "com.android.settings",
        "com.android.shell"
    )

    private fun sanitizePkg(pkg: String): String =
        pkg.replace(Regex("[^a-zA-Z0-9._-]"), "")

    internal fun isProtectedTarget(pkg: String): Boolean {
        val safe = sanitizePkg(pkg)
        return safe.isEmpty() || safe in PROTECTED_TARGETS
    }

    internal fun buildFreezeCommand(pkg: String): String? {
        if (isProtectedTarget(pkg)) return null
        return "pm disable-user --user 0 ${sanitizePkg(pkg)}"
    }

    internal fun buildUnfreezeCommand(pkg: String): String? {
        val safe = sanitizePkg(pkg)
        if (safe.isEmpty()) return null
        return "pm enable --user 0 $safe"
    }

    internal fun buildForceStopCommand(pkg: String): String? {
        if (isProtectedTarget(pkg)) return null
        return "am force-stop ${sanitizePkg(pkg)}"
    }

    suspend fun freezeApp(pkg: String): ShellResult {
        val cmd = buildFreezeCommand(pkg)
            ?: return ShellResult(-1, "", "拒绝冻结自身或核心系统组件 ($pkg)")
        return PrivilegedShell.exec(cmd, timeoutSec = 10)
    }

    suspend fun unfreezeApp(pkg: String): ShellResult {
        val cmd = buildUnfreezeCommand(pkg)
            ?: return ShellResult(-1, "", "无效包名 ($pkg)")
        return PrivilegedShell.exec(cmd, timeoutSec = 10)
    }

    suspend fun forceStopApp(pkg: String): ShellResult {
        val cmd = buildForceStopCommand(pkg)
            ?: return ShellResult(-1, "", "拒绝强行停止自身或核心系统组件 ($pkg)")
        return PrivilegedShell.exec(cmd, timeoutSec = 10)
    }
}
