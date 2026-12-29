package com.permguard.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.permguard.app.data.PolicyStore
import com.permguard.app.root.AppOpsController
import com.permguard.app.root.FirewallController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Re-syncs policy.json, Settings.Global motion config, and sensorservice uid states after device reboot.
 */
class BootSyncReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        val action = intent?.action ?: return
        if (action != Intent.ACTION_BOOT_COMPLETED && action != Intent.ACTION_LOCKED_BOOT_COMPLETED) {
            return
        }

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val config = PolicyStore.loadConfig(context)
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
