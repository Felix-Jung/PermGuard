package com.permguard.app.ui

import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.ui.draw.clip
import com.permguard.app.BuildConfig
import com.permguard.app.data.ReleaseInfo
import com.permguard.app.data.UpdateChecker
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kyant.backdrop.backdrops.layerBackdrop
import com.kyant.backdrop.backdrops.rememberCombinedBackdrop
import com.kyant.backdrop.backdrops.rememberLayerBackdrop
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PermGuardRoot(activity = this)
        }
    }
}

@Composable
private fun PermGuardRoot(
    activity: ComponentActivity,
    vm: MainViewModel = viewModel()
) {
    val state by vm.uiState.collectAsState()
    val systemDark = isSystemInDarkTheme()
    val darkTheme = when (state.config.themeMode) {
        "light" -> false
        "dark" -> true
        else -> systemDark
    }

    LaunchedEffect(darkTheme) {
        val barStyle = if (darkTheme) {
            SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        } else {
            SystemBarStyle.light(
                android.graphics.Color.TRANSPARENT,
                android.graphics.Color.TRANSPARENT
            )
        }
        activity.enableEdgeToEdge(statusBarStyle = barStyle, navigationBarStyle = barStyle)
    }

    PermGuardTheme(darkTheme = darkTheme) {
        SyncSystemBars()
        AppLockGate(state = state) {
            PermGuardApp(vm = vm, state = state)
        }
    }
}

@Suppress("DEPRECATION")
@Composable
private fun AppLockGate(
    state: MainUiState,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val isDark = LocalIsDarkTheme.current
    val keyguardManager = remember(context) {
        context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
    }

    var hasInitialized by remember { mutableStateOf(false) }
    var isUnlocked by remember { mutableStateOf(true) }
    var isAuthInFlight by remember { mutableStateOf(false) }
    var autoPromptedThisLock by remember { mutableStateOf(false) }

    val authLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        isAuthInFlight = false
        if (result.resultCode == Activity.RESULT_OK) {
            isUnlocked = true
        }
    }

    val launchCredentialPrompt: () -> Unit = {
        val km = keyguardManager
        if (km == null || !km.isDeviceSecure) {
            isUnlocked = true
        } else {
            val intent = runCatching {
                km.createConfirmDeviceCredentialIntent(
                    "解锁 PermGuard",
                    "验证身份以查看和修改权限规则"
                )
            }.getOrNull()
            if (intent == null) {
                isUnlocked = true
            } else {
                isAuthInFlight = true
                runCatching { authLauncher.launch(intent) }.onFailure {
                    isAuthInFlight = false
                    isUnlocked = true
                }
            }
        }
    }

    LaunchedEffect(state.isLoading, state.config.appLockEnabled) {
        if (!state.isLoading && !hasInitialized) {
            hasInitialized = true
            if (state.config.appLockEnabled && keyguardManager?.isDeviceSecure == true) {
                isUnlocked = false
                autoPromptedThisLock = false
            } else {
                isUnlocked = true
            }
        } else if (!state.config.appLockEnabled) {
            isUnlocked = true
        }
    }

    DisposableEffect(lifecycleOwner, state.config.appLockEnabled) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP && state.config.appLockEnabled && !isAuthInFlight) {
                isUnlocked = false
                autoPromptedThisLock = false
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val needsLock = hasInitialized && state.config.appLockEnabled && !isUnlocked

    LaunchedEffect(needsLock, autoPromptedThisLock) {
        if (needsLock && !autoPromptedThisLock && !isAuthInFlight) {
            autoPromptedThisLock = true
            launchCredentialPrompt()
        }
    }

    if (needsLock) {
        GlassCanvasBackdrop(modifier = Modifier.fillMaxSize()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 24.dp),
                contentAlignment = Alignment.Center
            ) {
                BentoCard(contentPadding = PaddingValues(24.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        TintedIconBox(
                            icon = PermIcons.ShieldCheck,
                            tint = PermPalette.accent(isDark),
                            bg = PermPalette.accentSoft(isDark),
                            size = 52.dp,
                            cornerRadius = 16.dp
                        )
                        Text(
                            text = "PermGuard 已锁定",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold,
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "请验证系统锁屏密码或生物识别以查看和修改权限规则",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark),
                            textAlign = TextAlign.Center
                        )
                        Spacer(Modifier.height(6.dp))
                        PrimaryPillButton(
                            text = "验证解锁",
                            onClick = launchCredentialPrompt,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        }
    } else {
        content()
    }
}

@Composable
private fun SyncSystemBars() {
    val isDark = LocalIsDarkTheme.current
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as? Activity)?.window ?: return@SideEffect
            val controller = WindowCompat.getInsetsController(window, view)
            controller.isAppearanceLightStatusBars = !isDark
            controller.isAppearanceLightNavigationBars = !isDark
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                @Suppress("DEPRECATION")
                window.isStatusBarContrastEnforced = false
                window.isNavigationBarContrastEnforced = false
            }
        }
    }
}

@Composable
private fun PermGuardApp(
    vm: MainViewModel,
    state: MainUiState
) {
    val isDark = LocalIsDarkTheme.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = 0, pageCount = { 6 })
    var logFilterPkg by remember { mutableStateOf<String?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    var hasCompletedInitialLoad by remember { mutableStateOf(false) }

    LaunchedEffect(state.isLoading) {
        if (!state.isLoading) {
            hasCompletedInitialLoad = true
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && hasCompletedInitialLoad) {
                vm.refreshCapabilitiesOnResume()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LaunchedEffect(state.snackbarMessage) {
        val msg = state.snackbarMessage ?: return@LaunchedEffect
        snackbarHostState.showSnackbar(msg)
        vm.consumeSnackbar()
    }

    LaunchedEffect(pagerState.settledPage) {
        if (pagerState.settledPage == 4) {
            vm.refreshLogs()
        }
    }

    val navItems = remember(state.blockedEventCount, state.noirSummary?.highRiskCount) {
        listOf(
            NavDockItem(label = "概览", icon = PermIcons.ShieldCheck),
            NavDockItem(label = "应用", icon = PermIcons.AppGrid),
            NavDockItem(label = "扫描", icon = PermIcons.Search),
            NavDockItem(label = "模板", icon = PermIcons.Layers),
            NavDockItem(
                label = "记录",
                icon = PermIcons.ActivityPulse,
                badgeCount = if (state.blockedEventCount > 0) 1 else 0
            ),
            NavDockItem(label = "设置", icon = PermIcons.Settings)
        )
    }

    BackHandler(enabled = state.selectedAppPkg != null) {
        vm.closeAppDetail()
    }

    GlassCanvasBackdrop(modifier = Modifier.fillMaxSize()) {
        AnimatedContent(
            targetState = state.selectedAppPkg,
            transitionSpec = {
                if (targetState != null) {
                    (slideInHorizontally(tween(220)) { it / 6 } + fadeIn(tween(200)))
                        .togetherWith(fadeOut(tween(150)))
                } else {
                    fadeIn(tween(180))
                        .togetherWith(slideOutHorizontally(tween(200)) { it / 6 } + fadeOut(tween(160)))
                }
            },
            label = "AppDetailTransition"
        ) { detailPkg ->
            if (detailPkg != null) {
                val appInfo = state.apps.firstOrNull { it.pkg == detailPkg }
                val appEvents = remember(state.events, detailPkg) {
                    state.events.filter { it.pkg == detailPkg }
                }
                AppDetailScreen(
                    pkg = detailPkg,
                    appInfo = appInfo,
                    appMeta = state.selectedAppMeta,
                    appAnalytics = state.selectedAppAnalytics,
                    appStatsRange = state.selectedAppStatsRange,
                    appEvents = appEvents,
                    appLabels = state.appLabels,
                    capabilities = state.capabilities,
                    config = state.config,
                    appAudit = state.selectedAppAudit,
                    isScanningAudit = state.isScanningAppAudit,
                    isLoading = state.isDetailLoading,
                    permStates = state.selectedAppOps,
                    templates = state.allTemplates,
                    snackbarHostState = snackbarHostState,
                    onBack = { vm.closeAppDetail() },
                    onSetMode = { spec, mode -> vm.setPermissionMode(detailPkg, spec, mode) },
                    onSetBulkMode = { specs, mode -> vm.setBulkPermissionMode(detailPkg, specs, mode) },
                    onApplyTemplate = { tpl -> vm.applyTemplateToApps(tpl, listOf(detailPkg)) },
                    onResetApp = { vm.resetApp(detailPkg) },
                    onToggleFakeLocation = { enabled -> vm.toggleAppFakeLocation(detailPkg, enabled) },
                    onToggleSpoofAndroidId = { enabled -> vm.toggleAppSpoofAndroidId(detailPkg, enabled) },
                    onSetCustomAndroidId = { customId -> vm.setCustomAndroidId(detailPkg, customId) },
                    onSetNetworkRule = { blockWifi, blockMobile ->
                        vm.setAppNetworkRule(detailPkg, blockWifi, blockMobile)
                    },
                    onSetAppFrozen = { frozen -> vm.setAppFrozen(detailPkg, frozen) },
                    onForceStopApp = { vm.forceStopApp(detailPkg) },
                    onSetAppStatsRange = { range -> vm.setAppStatsRange(range) },
                    onGrantFakeIgnore = { spec -> vm.grantFakeIgnore(detailPkg, spec) },
                    onRevokeRuntimePerm = { spec -> vm.revokeRuntimePermission(detailPkg, spec) },
                    onScanPrivacy = { vm.scanAppPrivacyAudit(detailPkg) },
                    onToggleTrackerBlock = { enabled -> vm.toggleAppTrackerBlocking(detailPkg, enabled) },
                    onBlockTrackerDomains = { domains -> vm.blockTrackerDomains(detailPkg, domains, enableNow = true) },
                    onRemoveTrackerBlockedDomain = { domain -> vm.removeTrackerBlockedDomain(detailPkg, domain) },
                    onAddTrackerAllowedDomain = { domain -> vm.addTrackerAllowedDomain(detailPkg, domain) },
                    onRemoveTrackerAllowedDomain = { domain -> vm.removeTrackerAllowedDomain(detailPkg, domain) },
                    xposedScope = state.xposedScope,
                    onAddToXposedScope = { vm.addAppsToXposedScope(listOf(detailPkg)) },
                    onViewAppLogs = {
                        logFilterPkg = detailPkg
                        vm.closeAppDetail()
                        scope.launch { pagerState.scrollToPage(4) }
                        vm.refreshLogs()
                    }
                )
            } else {
                val bgBackdrop = LocalBgBackdrop.current
                val contentBackdrop = rememberLayerBackdrop()
                val combinedBackdrop = if (bgBackdrop != null) {
                    rememberCombinedBackdrop(bgBackdrop, contentBackdrop)
                } else {
                    contentBackdrop
                }

                Box(modifier = Modifier.fillMaxSize()) {
                    // Sibling 1: Bi-directional HorizontalPager captured into contentBackdrop
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .layerBackdrop(contentBackdrop)
                    ) {
                        HorizontalPager(
                            state = pagerState,
                            beyondViewportPageCount = 5,
                            modifier = Modifier.fillMaxSize()
                        ) { page ->
                            when (page) {
                                0 -> OverviewScreen(
                                    state = state,
                                    onRefresh = { vm.refreshAll() },
                                    onSyncNow = { vm.syncPolicyNow() },
                                    onQuickHarden = { vm.quickApplyBalancedToAllThirdParty() },
                                    onApplyTemplateToPackages = { tpl, pkgs -> vm.applyTemplateToApps(tpl, pkgs) },
                                    onToggleAutoNewApp = { enabled, tplId -> vm.setAutoApplyNewApps(enabled, tplId) },
                                    onToggleStrictBg = { vm.setStrictBackgroundMode(it) },
                                    onToggleMotionPrecision = { vm.setMotionSensorPrecisionOnly(it) },
                                    onUpdateFakeLocation = { enabled, lat, lng ->
                                        vm.setFakeLocationConfig(enabled, lat, lng)
                                    },
                                    onToggleLogAll = { vm.setLogAllAccess(it) },
                                    onSetThemeMode = { vm.setThemeMode(it) },
                                    onSetPrivilegeMode = { vm.setPrivilegeMode(it) },
                                    onRequestRoot = { vm.requestRootAndRefresh() },
                                    onRequestShizukuAuth = { vm.requestShizukuAuth() },
                                    onOpenOnboarding = { vm.openOnboarding() },
                                    onUndoChange = { vm.undoChange(it) },
                                    onClearUndoHistory = { vm.clearUndoHistory() },
                                    onExportJson = { vm.exportConfigJson() },
                                    onImportJson = { vm.importConfigJson(it) },
                                    onGoApps = { scope.launch { pagerState.animateScrollToPage(1) } },
                                    onGoLogs = {
                                        scope.launch { pagerState.animateScrollToPage(4) }
                                        vm.refreshLogs()
                                    },
                                    onOpenApp = { vm.openAppDetail(it) },
                                    onOpenGlobalNoir = { scope.launch { pagerState.animateScrollToPage(2) } }
                                )

                                1 -> AppsScreen(
                                    state = state,
                                    onOpenApp = { vm.openAppDetail(it) },
                                    onBatchApplyTemplate = { tpl, pkgs -> vm.applyTemplateToApps(tpl, pkgs) },
                                    onSetPermForApp = { pkg, spec, mode -> vm.setPermissionMode(pkg, spec, mode) },
                                    onApplyOpToApps = { spec, mode, pkgs -> vm.applyOpModeToApps(spec, mode, pkgs) },
                                    onRefresh = { vm.refreshAll() },
                                    onOpenGlobalNoir = { scope.launch { pagerState.animateScrollToPage(2) } }
                                )

                                2 -> NoirScanScreen(
                                    state = state,
                                    onStartScan = { vm.startGlobalPrivacyScan() },
                                    onBatchBlockTrackers = { apps -> vm.applyNoirBatchBlockTrackers(apps) },
                                    onAddAppsToScope = { pkgs -> vm.addAppsToXposedScope(pkgs) },
                                    onFullRescan = { vm.startGlobalPrivacyScan(fullRescan = true) },
                                    onOpenApp = { vm.openAppDetail(it) }
                                )

                                3 -> TemplatesScreen(
                                    state = state,
                                    onApplyToPackages = { tpl, pkgs -> vm.applyTemplateToApps(tpl, pkgs) },
                                    onSetAsNewAppTemplate = { tplId -> vm.setAutoApplyNewApps(true, tplId) },
                                    onToggleAutoNewApp = { enabled, tplId -> vm.setAutoApplyNewApps(enabled, tplId) },
                                    onToggleStrictBg = { vm.setStrictBackgroundMode(it) },
                                    onSaveCustomTemplate = { vm.saveCustomTemplate(it) },
                                    onDeleteCustomTemplate = { vm.deleteCustomTemplate(it) }
                                )

                                4 -> LogsScreen(
                                    state = state,
                                    initialPkgFilter = logFilterPkg,
                                    onClearInitialPkgFilter = { logFilterPkg = null },
                                    onRefresh = { vm.refreshLogs() },
                                    onClearLogs = { vm.clearLogs() },
                                    onOpenApp = { vm.openAppDetail(it) },
                                    onQuickSetPerm = { pkg, op, mode -> vm.setPermissionModeByOp(pkg, op, mode) },
                                    onSetStatsRange = { vm.setGlobalStatsRange(it) },
                                    onAllowTrackerDomain = { pkg, domain -> vm.addTrackerAllowedDomain(pkg, domain) },
                                    onRemoveTrackerRule = { pkg, rule -> vm.removeTrackerBlockedDomain(pkg, rule) }
                                )

                                5 -> SettingsScreen(
                                    state = state,
                                    onSetThemeMode = { vm.setThemeMode(it) },
                                    onSetPrivilegeMode = { vm.setPrivilegeMode(it) },
                                    onRequestShizukuAuth = { vm.requestShizukuAuth() },
                                    onSyncNow = { vm.syncPolicyNow() },
                                    onRefresh = { vm.refreshAll() },
                                    onToggleLogAll = { vm.setLogAllAccess(it) },
                                    onToggleMotionPrecision = { vm.setMotionSensorPrecisionOnly(it) },
                                    onUpdateFakeLocation = { enabled, lat, lng ->
                                        vm.setFakeLocationConfig(enabled, lat, lng)
                                    },
                                    onToggleAppSpoofAndroidId = { pkg, enabled ->
                                        vm.toggleAppSpoofAndroidId(pkg, enabled)
                                    },
                                    onSetCustomAndroidId = { pkg, customId ->
                                        vm.setCustomAndroidId(pkg, customId)
                                    },
                                    onUndoChange = { vm.undoChange(it) },
                                    onClearUndoHistory = { vm.clearUndoHistory() },
                                    onExportJson = { vm.exportConfigJson() },
                                    onImportJson = { vm.importConfigJson(it) },
                                    onOpenApp = { vm.openAppDetail(it) },
                                    onSetAppLockEnabled = { vm.setAppLockEnabled(it) },
                                    onSetWhitelistPackages = { vm.setWhitelistPackages(it) },
                                    onSetStatsRetentionDays = { vm.setStatsRetentionDays(it) },
                                    onClearAllStatsAndLogs = { vm.clearAllStatsAndLogs() },
                                    onResetAllRules = { vm.resetAllRules() },
                                    onToggleAutoCheckUpdate = { vm.setAutoCheckUpdate(it) },
                                    onCheckUpdateNow = { vm.checkForUpdates(manual = true) }
                                )
                            }
                        }
                    }

                    SnackbarHost(
                        hostState = snackbarHostState,
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .navigationBarsPadding()
                            .padding(bottom = 86.dp, start = 16.dp, end = 16.dp)
                    ) { data ->
                        Snackbar(
                            shape = RoundedCornerShape(14.dp),
                            containerColor = if (isDark) PermPalette.ElevatedCardHigh else PermPalette.TextPrimaryLight,
                            contentColor = if (isDark) PermPalette.TextPrimaryDark else PermPalette.CeramicSurface
                        ) {
                            Text(
                                text = data.visuals.message,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Medium
                            )
                        }
                    }

                    // Sibling 2: Draggable Kyant0 Liquid Glass Bottom Tabs synced with HorizontalPager
                    SiblingLiquidBottomBar(
                        pagerState = pagerState,
                        items = navItems,
                        backdrop = combinedBackdrop,
                        onSelectTab = { idx ->
                            if (idx == 4) {
                                vm.refreshLogs()
                            }
                        },
                        modifier = Modifier.align(Alignment.BottomCenter)
                    )
                }
            }
        }
    }

    if (state.showOnboardingSheet) {
        WelcomeSetupSheet(
            capabilities = state.capabilities,
            isRequestingAuth = state.isRequestingAuth,
            onRequestRoot = { vm.requestRootAndRefresh() },
            onRequestShizukuAuth = { vm.requestShizukuAuth() },
            onDismiss = { vm.dismissOnboarding() }
        )
    }

    state.availableUpdate?.let { release ->
        val ctx = LocalContext.current
        UpdateAvailableDialog(
            release = release,
            downloadProgress = state.updateDownloadProgress,
            onDownloadAndInstall = { vm.downloadAndInstallUpdate(release) },
            onOpenInBrowser = {
                val targetUrl = release.apkDownloadUrl ?: release.htmlUrl
                runCatching {
                    ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(targetUrl)))
                }
            },
            onIgnoreVersion = { vm.ignoreUpdateVersion(release.tagName) },
            onDismiss = { vm.dismissUpdateDialog() }
        )
    }

    if (state.busyMessage != null) {
        Dialog(
            onDismissRequest = {},
            properties = DialogProperties(dismissOnBackPress = false, dismissOnClickOutside = false)
        ) {
            BentoCard(contentPadding = PaddingValues(horizontal = 20.dp, vertical = 18.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.4.dp,
                        color = PermPalette.accent(isDark)
                    )
                    Text(
                        text = state.busyMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = PermPalette.textPrimary(isDark)
                    )
                }
            }
        }
    }
}

@Composable
private fun UpdateAvailableDialog(
    release: ReleaseInfo,
    downloadProgress: Float?,
    onDownloadAndInstall: () -> Unit,
    onOpenInBrowser: () -> Unit,
    onIgnoreVersion: () -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val isDownloading = downloadProgress != null
    val sizeText = UpdateChecker.formatFileSize(release.apkSizeBytes)

    Dialog(onDismissRequest = { if (!isDownloading) onDismiss() }) {
        BentoCard(contentPadding = PaddingValues(20.dp)) {
            Column(
                modifier = Modifier.fillMaxWidth(),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TintedIconBox(
                        icon = PermIcons.Import,
                        tint = accent,
                        bg = PermPalette.accentSoft(isDark),
                        size = 40.dp,
                        cornerRadius = 12.dp
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "发现新版本 ${release.tagName}",
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                            color = PermPalette.textPrimary(isDark)
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            SoftPill(
                                text = "当前 v${BuildConfig.VERSION_NAME}",
                                bg = PermPalette.cardHigh(isDark),
                                textColor = PermPalette.textSecondary(isDark)
                            )
                            if (sizeText.isNotEmpty()) {
                                SoftPill(
                                    text = sizeText,
                                    bg = PermPalette.successContainer(isDark),
                                    textColor = PermPalette.successText(isDark)
                                )
                            }
                        }
                    }
                }

                if (release.releaseNotes.isNotBlank()) {
                    InsetTile(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 220.dp),
                        contentPadding = PaddingValues(0.dp)
                    ) {
                        Text(
                            text = release.releaseNotes,
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark),
                            modifier = Modifier
                                .verticalScroll(rememberScrollState())
                                .padding(14.dp)
                        )
                    }
                }

                if (downloadProgress != null) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "正在下载安装包…",
                                style = MaterialTheme.typography.labelMedium,
                                color = PermPalette.textPrimary(isDark)
                            )
                            Text(
                                text = "${(downloadProgress * 100).toInt()}%",
                                style = MaterialTheme.typography.labelMedium,
                                color = accent
                            )
                        }
                        LinearProgressIndicator(
                            progress = { downloadProgress },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = accent,
                            trackColor = PermPalette.cardHigh(isDark)
                        )
                    }
                }

                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Button(
                        onClick = onDownloadAndInstall,
                        enabled = !isDownloading,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(46.dp),
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PermPalette.primaryCtaBg(isDark),
                            contentColor = PermPalette.primaryCtaText(isDark)
                        ),
                        elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp)
                    ) {
                        Icon(
                            imageVector = PermIcons.Import,
                            contentDescription = null,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = if (isDownloading) "下载中…" else "立即下载并安装",
                            style = MaterialTheme.typography.labelLarge
                        )
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = onOpenInBrowser, enabled = !isDownloading) {
                            Text("浏览器打开", color = PermPalette.textSecondary(isDark))
                        }
                        Row {
                            TextButton(onClick = onIgnoreVersion, enabled = !isDownloading) {
                                Text("忽略此版", color = PermPalette.mutedText(isDark))
                            }
                            TextButton(onClick = onDismiss, enabled = !isDownloading) {
                                Text("稍后", color = PermPalette.textSecondary(isDark))
                            }
                        }
                    }
                }
            }
        }
    }
}
