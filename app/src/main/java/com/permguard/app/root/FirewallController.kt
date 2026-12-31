package com.permguard.app.root

data class NetworkBlockRule(
    val blockWifi: Boolean,
    val blockMobile: Boolean
) {
    val hasAnyBlock: Boolean get() = blockWifi || blockMobile
}

/**
 * Per-app root network firewall with independent Wi-Fi and Mobile Data blocking using a
 * dedicated, reversible `PERMGUARD_FW` chain in both `iptables` and `ip6tables` (`OUTPUT -j PERMGUARD_FW`).
 * Strictly guards core system UIDs (< 10000) and PermGuard itself from ever being locked out.
 */
object FirewallController {

    const val CHAIN = "PERMGUARD_FW"
    private const val SELF_PKG = "com.permguard.app"
    private const val MIN_APP_UID = 10000

    private val WIFI_IFACES = listOf("wlan+", "swlan+")
    private val MOBILE_IFACES = listOf("rmnet+", "r_rmnet+", "ccmni+", "pdp+", "ww+", "v4-rmnet+", "v4-ccmni+")

    private fun isGuardable(pkg: String, uid: Int): Boolean {
        return uid >= MIN_APP_UID && pkg.isNotBlank() && pkg != SELF_PKG
    }

    fun buildRulesByUid(
        blockedWifiPackages: Set<String>,
        blockedMobilePackages: Set<String>,
        pkgToUid: Map<String, Int>
    ): Map<Int, NetworkBlockRule> {
        val allPkgs = blockedWifiPackages + blockedMobilePackages
        val map = LinkedHashMap<Int, NetworkBlockRule>()
        allPkgs.forEach { pkg ->
            if (pkg.isBlank() || pkg == SELF_PKG) return@forEach
            val uid = pkgToUid[pkg] ?: return@forEach
            if (uid < MIN_APP_UID) return@forEach
            val prev = map[uid]
            val wifi = (prev?.blockWifi == true) || (pkg in blockedWifiPackages)
            val mobile = (prev?.blockMobile == true) || (pkg in blockedMobilePackages)
            if (wifi || mobile) {
                map[uid] = NetworkBlockRule(blockWifi = wifi, blockMobile = mobile)
            }
        }
        return map
    }

    internal fun buildFirewallSyncCommandsForTest(rulesByUid: Map<Int, NetworkBlockRule>): String {
        val validEntries = rulesByUid.entries
            .filter { (uid, rule) -> uid >= MIN_APP_UID && rule.hasAnyBlock }
            .sortedBy { it.key }

        return buildString {
            appendLine("for bin in iptables ip6tables; do")
            appendLine("  ${'$'}bin -w -N $CHAIN 2>/dev/null || true")
            appendLine("  ${'$'}bin -w -C OUTPUT -j $CHAIN 2>/dev/null || ${'$'}bin -w -I OUTPUT 1 -j $CHAIN")
            appendLine("  ${'$'}bin -w -F $CHAIN 2>/dev/null || true")
            validEntries.forEach { (uid, rule) ->
                when {
                    rule.blockWifi && rule.blockMobile -> {
                        appendLine("  ${'$'}bin -w -A $CHAIN -m owner --uid-owner $uid -j REJECT")
                    }
                    rule.blockWifi -> {
                        WIFI_IFACES.forEach { iface ->
                            appendLine("  ${'$'}bin -w -A $CHAIN -o $iface -m owner --uid-owner $uid -j REJECT")
                        }
                    }
                    rule.blockMobile -> {
                        MOBILE_IFACES.forEach { iface ->
                            appendLine("  ${'$'}bin -w -A $CHAIN -o $iface -m owner --uid-owner $uid -j REJECT")
                        }
                    }
                }
            }
            append("done")
        }
    }

    /**
     * Atomically flushes and re-applies the full `PERMGUARD_FW` chain in one `su -c` batch call.
     */
    suspend fun syncAllNetworkRules(rulesByUid: Map<Int, NetworkBlockRule>): ShellResult {
        val backend = PrivilegedShell.resolveActiveBackend()
        if (backend != ActiveBackend.ROOT) {
            return ShellResult(-1, "", "防火墙需要 Root 权限（当前为 ${backend.label}）")
        }
        val cmd = buildFirewallSyncCommandsForTest(rulesByUid)
        return RootShell.execRootOnly(cmd, timeoutSec = 15)
    }

    /**
     * Updates a single package's Wi-Fi / Mobile Data firewall rule in `PERMGUARD_FW`.
     */
    suspend fun setPackageNetworkRule(
        pkg: String,
        uid: Int,
        blockWifi: Boolean,
        blockMobile: Boolean
    ): ShellResult {
        if (!isGuardable(pkg, uid)) {
            return ShellResult(-1, "", "拒绝拦截核心系统或自身网络 ($pkg / uid=$uid)")
        }
        val backend = PrivilegedShell.resolveActiveBackend()
        if (backend != ActiveBackend.ROOT) {
            return ShellResult(-1, "", "防火墙需要 Root 权限（当前为 ${backend.label}）")
        }
        val cmd = buildString {
            appendLine("for bin in iptables ip6tables; do")
            appendLine("  ${'$'}bin -w -N $CHAIN 2>/dev/null || true")
            appendLine("  ${'$'}bin -w -C OUTPUT -j $CHAIN 2>/dev/null || ${'$'}bin -w -I OUTPUT 1 -j $CHAIN")
            appendLine("  while ${'$'}bin -w -D $CHAIN -m owner --uid-owner $uid -j REJECT 2>/dev/null; do :; done")
            (WIFI_IFACES + MOBILE_IFACES).forEach { iface ->
                appendLine("  while ${'$'}bin -w -D $CHAIN -o $iface -m owner --uid-owner $uid -j REJECT 2>/dev/null; do :; done")
            }
            when {
                blockWifi && blockMobile -> {
                    appendLine("  ${'$'}bin -w -A $CHAIN -m owner --uid-owner $uid -j REJECT")
                }
                blockWifi -> {
                    WIFI_IFACES.forEach { iface ->
                        appendLine("  ${'$'}bin -w -A $CHAIN -o $iface -m owner --uid-owner $uid -j REJECT")
                    }
                }
                blockMobile -> {
                    MOBILE_IFACES.forEach { iface ->
                        appendLine("  ${'$'}bin -w -A $CHAIN -o $iface -m owner --uid-owner $uid -j REJECT")
                    }
                }
            }
            append("done")
        }
        return RootShell.execRootOnly(cmd, timeoutSec = 10)
    }
}
