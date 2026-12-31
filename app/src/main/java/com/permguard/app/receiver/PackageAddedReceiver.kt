package com.permguard.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.UserManager
import com.permguard.app.data.PolicyStore
import com.permguard.app.model.PermCatalog
import com.permguard.app.root.AppOpsController
import com.permguard.app.root.PrivilegeMode
import com.permguard.app.root.PrivilegedShell
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Automatically applies the selected default permission template whenever a new user app is installed.
 * Ignores app updates (EXTRA_REPLACING == true), core framework components, and user-whitelisted apps.
 */
class PackageAddedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_PACKAGE_ADDED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return
        val userUnlocked = runCatching {
            context.getSystemService(UserManager::class.java)?.isUserUnlocked != false
        }.getOrDefault(false)
        if (!userUnlocked) return

        val pkg = intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: return
        if (pkg == context.packageName) return
        if (PermCatalog.isFrameworkExcludedFromBulk(pkg)) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val config = PolicyStore.loadConfigSafely(context) ?: return@launch
                if (!config.autoApplyNewApps) return@launch
                if (pkg in config.whitelistPackages) return@launch
                if (config.appRules.containsKey(pkg)) return@launch

                PrivilegedShell.preferredMode = PrivilegeMode.fromWire(config.privilegeMode)
                val template = PolicyStore.findTemplate(config, config.autoTemplateId) ?: return@launch
                if (template.rules.isEmpty()) return@launch

                val updatedMap = config.appRules.toMutableMap()
                updatedMap[pkg] = template.rules.toMap()
                val saved = PolicyStore.saveConfig(context, config.copy(appRules = updatedMap))

                AppOpsController.applyRulesBatch(
                    pkg = pkg,
                    rules = template.rules,
                    grantedPermissions = emptySet(),
                    motionPrecisionOnly = config.motionSensorPrecisionOnly
                )
                PolicyStore.syncToSystemServer(saved)
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}
