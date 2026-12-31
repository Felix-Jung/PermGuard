package com.permguard.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import com.permguard.app.data.PolicyStore
import com.permguard.app.root.AppOpsController
import com.permguard.app.root.FirewallController
import com.permguard.app.root.PrivilegeMode
import com.permguard.app.root.PrivilegedShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Re-syncs policy.json, sensorservice uid states, and iptables firewall rules after device reboot.
 * Only runs once credential-encrypted storage is unlocked and an existing valid config is loaded,
 * preventing empty default rules from overwriting `/data/system/permguard/policy.json`.
 */
class BootSyncReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_BOOT_COMPLETED) return
        val userUnlocked = runCatching {
            context.getSystemService(UserManager::class.java)?.isUserUnlocked != false
        }.getOrDefault(false)
        if (!userUnlocked) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val config = PolicyStore.loadConfigSafely(context) ?: return@launch
                PrivilegedShell.preferredMode = PrivilegeMode.fromWire(config.privilegeMode)
                PolicyStore.syncToSystemServer(config)
                AppOpsController.syncAllMotionSensorStates(config)
                val allNetBlocked = config.blockedWifiPackages + config.blockedMobilePackages
                if (allNetBlocked.isNotEmpty()) {
                    val pm = context.packageManager
                    val pkgToUid = HashMap<String, Int>(allNetBlocked.size)
                    allNetBlocked.forEach { pkg ->
                        runCatching {
                            pkgToUid[pkg] = pm.getApplicationInfo(pkg, 0).uid
                        }
                    }
                    val rulesByUid = FirewallController.buildRulesByUid(
                        config.blockedWifiPackages,
                        config.blockedMobilePackages,
                        pkgToUid
                    )
                    FirewallController.syncAllNetworkRules(rulesByUid)
                }
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}
