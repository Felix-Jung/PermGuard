package com.permguard.app.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.permguard.app.data.PolicyStore
import com.permguard.app.model.PermCatalog
import com.permguard.app.root.AppOpsController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Automatically applies the selected default permission template whenever a new user app is installed.
 * Ignores app updates (EXTRA_REPLACING == true) so user customizations are never overwritten.
 */
class PackageAddedReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action != Intent.ACTION_PACKAGE_ADDED) return
        if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return

        val pkg = intent.data?.schemeSpecificPart?.takeIf { it.isNotBlank() } ?: return
        if (pkg == context.packageName) return
        if (PermCatalog.isFrameworkExcludedFromBulk(pkg)) return

        val pendingResult = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val config = PolicyStore.loadConfig(context)
                if (!config.autoApplyNewApps) return@launch
                if (config.appRules.containsKey(pkg)) return@launch

                val template = PolicyStore.findTemplate(config, config.autoTemplateId) ?: return@launch
                if (template.rules.isEmpty()) return@launch

                val updatedMap = config.appRules.toMutableMap()
                updatedMap[pkg] = template.rules.toMap()
                val saved = PolicyStore.saveConfig(context, config.copy(appRules = updatedMap))

                AppOpsController.applyRulesBatch(pkg, template.rules, grantedPermissions = emptySet())
                PolicyStore.syncToSystemServer(saved)
            } catch (_: Throwable) {
            } finally {
                pendingResult.finish()
            }
        }
    }
}
