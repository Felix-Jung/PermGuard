package com.permguard.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.model.InstalledAppInfo
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermCategory
import com.permguard.app.model.PermMode
import com.permguard.app.model.PermSpec
import com.permguard.app.model.PermTemplate

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun AppsScreen(
    state: MainUiState,
    onOpenApp: (String) -> Unit,
    onBatchApplyTemplate: (PermTemplate, List<String>) -> Unit,
    onSetPermForApp: (String, PermSpec, PermMode) -> Unit,
    onApplyOpToApps: (PermSpec, PermMode, List<String>) -> Unit,
    onOpenGlobalNoir: () -> Unit = {}
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    // 0 = 按应用, 1 = 按权限
    var viewMode by remember { mutableIntStateOf(0) }

    // By-App state
    var query by remember { mutableStateOf("") }
    var filterIndex by remember { mutableIntStateOf(0) } // 0: 全部第三方, 1: 已设规则, 2: 已冻结, 3: 含系统
    var multiSelectMode by remember { mutableStateOf(false) }
    var selectedPkgs by remember { mutableStateOf(setOf<String>()) }
    var showBatchTemplateSheet by remember { mutableStateOf(false) }

    val frozenCount = remember(state.apps) { state.apps.count { it.isDisabled } }

    // By-Permission state
    var selectedSpecOp by remember { mutableStateOf(PermCatalog.ALL_SPECS.first().op) }
    var permAppQuery by remember { mutableStateOf("") }
    var permOnlyDeclared by remember { mutableStateOf(false) }
    var showPermPickerSheet by remember { mutableStateOf(false) }
    var showPermBulkSheet by remember { mutableStateOf(false) }
    var editingPermApp by remember { mutableStateOf<InstalledAppInfo?>(null) }

    val filteredApps = remember(state.apps, state.config, query, filterIndex) {
        val q = query.trim().lowercase()
        val managed = state.managedPackages
        state.apps.filter { app ->
            val matchFilter = when (filterIndex) {
                0 -> !app.isSystem
                1 -> app.pkg in managed
                2 -> app.isDisabled
                else -> true
            }
            val matchQuery = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.pkg.lowercase().contains(q)
            matchFilter && matchQuery
        }.sortedWith(
            compareByDescending<InstalledAppInfo> {
                val r = state.config.appRules[it.pkg]?.size ?: 0
                val spoof = (if (it.pkg in state.config.fakeLocationPackages) 1 else 0) +
                    (if (it.pkg in state.config.spoofAndroidIdPackages) 1 else 0)
                val net = (if (state.config.isWifiBlocked(it.pkg)) 1 else 0) +
                    (if (state.config.isMobileBlocked(it.pkg)) 1 else 0)
                val tracker = if (it.pkg in state.activeTrackerPackages) 1 else 0
                r + spoof + net + tracker
            }.thenBy { it.isSystem }
                .thenBy { it.label.lowercase() }
        )
    }

    val selectedSpec = remember(selectedSpecOp) {
        PermCatalog.BY_OP[selectedSpecOp] ?: PermCatalog.ALL_SPECS.first()
    }
    val thirdPartyApps = state.thirdPartyApps
    val declaredThirdPartyCount = remember(thirdPartyApps, selectedSpec) {
        thirdPartyApps.count { selectedSpec.isDeclaredIn(it.declaredPermissions) }
    }
    val matchingPermApps = remember(thirdPartyApps, state.config.appRules, selectedSpec, permAppQuery, permOnlyDeclared) {
        val q = permAppQuery.trim().lowercase()
        thirdPartyApps.filter { app ->
            val declOk = !permOnlyDeclared || selectedSpec.isDeclaredIn(app.declaredPermissions)
            val qOk = q.isEmpty() ||
                app.label.lowercase().contains(q) ||
                app.pkg.lowercase().contains(q)
            declOk && qOk
        }.sortedWith(
            compareByDescending<InstalledAppInfo> {
                val m = state.config.appRules[it.pkg]?.get(selectedSpec.op) ?: PermMode.DEFAULT
                m != PermMode.DEFAULT
            }.thenByDescending {
                selectedSpec.isDeclaredIn(it.declaredPermissions)
            }.thenBy { it.label.lowercase() }
        )
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        Column(modifier = Modifier.fillMaxSize()) {
            // Top Header (Matches Screen 2 推送通道 header!)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = if (multiSelectMode && viewMode == 0) "已选 ${selectedPkgs.size} 款" else "应用权限",
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "共 ${state.apps.size} 款应用 · ${state.managedAppCount} 款已管控",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                if (viewMode == 0) {
                    if (multiSelectMode) {
                        val selectablePkgs = remember(filteredApps, state.config.whitelistPackages) {
                            filteredApps.filterNot {
                                PermCatalog.isFrameworkExcludedFromBulk(it.pkg) ||
                                    it.pkg in state.config.whitelistPackages
                            }.map { it.pkg }.toSet()
                        }
                        val allSelected = selectablePkgs.isNotEmpty() && selectablePkgs.all { it in selectedPkgs }
                        SoftPill(
                            text = if (allSelected) "全不选" else "全选",
                            bg = PermPalette.card(isDark),
                            textColor = PermPalette.textPrimary(isDark),
                            onClick = {
                                selectedPkgs = if (allSelected) emptySet() else selectablePkgs
                            }
                        )
                        SoftPill(
                            text = "完成",
                            bg = accent,
                            textColor = Color.White,
                            onClick = {
                                multiSelectMode = false
                                selectedPkgs = emptySet()
                            }
                        )
                    } else {
                        SoftPill(
                            text = if (state.noirScanning) "扫描中" else "全局扫描",
                            bg = PermPalette.card(isDark),
                            textColor = PermPalette.textPrimary(isDark),
                            onClick = onOpenGlobalNoir
                        )
                        SoftPill(
                            text = "批量管理",
                            bg = accent,
                            textColor = Color.White,
                            onClick = { multiSelectMode = true }
                        )
                    }
                }
            }

            // Full-Width Pill Segmented Switcher (Exact Screen 3 Bark 模式 / Webhook 模式 style!)
            BentoModeSwitcher(
                selectedIndex = viewMode,
                onSelect = { idx ->
                    viewMode = idx
                    if (idx != 0) {
                        multiSelectMode = false
                        selectedPkgs = emptySet()
                    }
                },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp)
            )

            Spacer(Modifier.height(10.dp))

            Crossfade(
                targetState = viewMode,
                animationSpec = tween(160),
                label = "AppsBentoModeCrossfade",
                modifier = Modifier.weight(1f)
            ) { mode ->
                if (mode == 0) {
                    // MODE 0: BY APP
                    Column(modifier = Modifier.fillMaxSize()) {
                        CleanSearchBar(
                            value = query,
                            onValueChange = { query = it },
                            placeholder = "搜索应用名或包名",
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        Spacer(Modifier.height(10.dp))

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 16.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            QuietChip(
                                label = "全部第三方 (${state.thirdPartyAppCount})",
                                selected = filterIndex == 0,
                                onClick = { filterIndex = 0 }
                            )
                            QuietChip(
                                label = "已设规则 (${state.managedAppCount})",
                                selected = filterIndex == 1,
                                onClick = { filterIndex = 1 }
                            )
                            QuietChip(
                                label = "已冻结 ($frozenCount)",
                                selected = filterIndex == 2,
                                onClick = { filterIndex = 2 }
                            )
                            QuietChip(
                                label = "含系统 (${state.apps.size})",
                                selected = filterIndex == 3,
                                onClick = { filterIndex = 3 }
                            )
                        }

                        Spacer(Modifier.height(10.dp))

                        if (state.isLoading && state.apps.isEmpty()) {
                            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                                CircularProgressIndicator(strokeWidth = 2.5.dp, color = accent)
                            }
                        } else if (filteredApps.isEmpty()) {
                            EmptyStatePanel(
                                icon = PermIcons.AppGrid,
                                title = "没有匹配的应用",
                                subtitle = "可清空搜索关键词或切换上方筛选标签",
                                actionLabel = if (query.isNotEmpty() || filterIndex != 0) "查看第三方应用" else null,
                                onAction = {
                                    query = ""
                                    filterIndex = 0
                                }
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(
                                    start = 16.dp,
                                    end = 16.dp,
                                    top = 2.dp,
                                    bottom = navBottom + if (multiSelectMode && selectedPkgs.isNotEmpty()) 176.dp else 108.dp
                                ),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                items(filteredApps, key = { it.pkg }) { app ->
                                    val rules = state.config.appRules[app.pkg].orEmpty()
                                    val ignoreCount = rules.values.count { it == PermMode.IGNORE }
                                    val fgCount = rules.values.count { it == PermMode.FOREGROUND }
                                    val denyCount = rules.values.count { it == PermMode.DENY }
                                    val allowCount = rules.values.count { it == PermMode.ALLOW }
                                    val isFake = app.pkg in state.config.fakeLocationPackages ||
                                        app.pkg in state.config.spoofAndroidIdPackages
                                    val wifiBlocked = state.config.isWifiBlocked(app.pkg)
                                    val mobileBlocked = state.config.isMobileBlocked(app.pkg)
                                    val trackerDomainCount = if (app.pkg in state.activeTrackerPackages) {
                                        state.config.trackerBlockedDomains[app.pkg]?.size ?: 0
                                    } else {
                                        0
                                    }
                                    val hasControl = ignoreCount + fgCount + denyCount + allowCount > 0 ||
                                        isFake || wifiBlocked || mobileBlocked || trackerDomainCount > 0
                                    val isChecked = app.pkg in selectedPkgs

                                    BentoCard(
                                        contentPadding = PaddingValues(14.dp),
                                        onClick = {
                                            if (multiSelectMode) {
                                                selectedPkgs = if (isChecked) {
                                                    selectedPkgs - app.pkg
                                                } else {
                                                    selectedPkgs + app.pkg
                                                }
                                            } else {
                                                onOpenApp(app.pkg)
                                            }
                                        }
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            if (multiSelectMode) {
                                                Box(
                                                    modifier = Modifier
                                                        .size(22.dp)
                                                        .clip(CircleShape)
                                                        .background(if (isChecked) accent else Color.Transparent)
                                                        .border(
                                                            width = 1.5.dp,
                                                            color = if (isChecked) accent else PermPalette.textSecondary(isDark).copy(alpha = 0.45f),
                                                            shape = CircleShape
                                                        ),
                                                    contentAlignment = Alignment.Center
                                                ) {
                                                    if (isChecked) {
                                                        Icon(
                                                            imageVector = PermIcons.Check,
                                                            contentDescription = null,
                                                            tint = Color.White,
                                                            modifier = Modifier.size(13.dp)
                                                        )
                                                    }
                                                }
                                            }

                                            AppIconBadge(pkg = app.pkg, size = 42.dp)

                                            Column(
                                                modifier = Modifier.weight(1f),
                                                verticalArrangement = Arrangement.spacedBy(4.dp)
                                            ) {
                                                Row(
                                                    verticalAlignment = Alignment.CenterVertically,
                                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                                ) {
                                                    Text(
                                                        text = app.label,
                                                        style = MaterialTheme.typography.titleMedium,
                                                        fontWeight = FontWeight.Bold,
                                                        color = PermPalette.textPrimary(isDark),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis,
                                                        modifier = Modifier.weight(1f, fill = false)
                                                    )
                                                    if (app.isDisabled) {
                                                        SoftPill(
                                                            text = "已冻结",
                                                            bg = if (isDark) Color(0xFF1E293B) else Color(0xFFE2E8F0),
                                                            textColor = if (isDark) Color(0xFF93C5FD) else Color(0xFF334155)
                                                        )
                                                    }
                                                    if (app.isSystem) {
                                                        SoftPill(
                                                            text = "系统",
                                                            bg = ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                                            textColor = ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                                        )
                                                    }
                                                }

                                                if (hasControl) {
                                                    FlowRow(
                                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                                        verticalArrangement = Arrangement.spacedBy(5.dp)
                                                    ) {
                                                        if (ignoreCount > 0) {
                                                            SoftPill(
                                                                text = "$ignoreCount 返回空",
                                                                bg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                                                                textColor = ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                                                            )
                                                        }
                                                        if (fgCount > 0) {
                                                            SoftPill(
                                                                text = "$fgCount 仅前台",
                                                                bg = ModeColors.pillBgFor(PermMode.FOREGROUND, isDark),
                                                                textColor = ModeColors.pillTextFor(PermMode.FOREGROUND, isDark)
                                                            )
                                                        }
                                                        if (denyCount > 0) {
                                                            SoftPill(
                                                                text = "$denyCount 拒绝",
                                                                bg = ModeColors.pillBgFor(PermMode.DENY, isDark),
                                                                textColor = ModeColors.pillTextFor(PermMode.DENY, isDark)
                                                            )
                                                        }
                                                        if (allowCount > 0) {
                                                            SoftPill(
                                                                text = "$allowCount 允许",
                                                                bg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                                                                textColor = ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                                                            )
                                                        }
                                                        if (isFake) {
                                                            SoftPill(
                                                                text = "已伪装",
                                                                bg = ModeColors.pillBgForAction("FAKE", isDark),
                                                                textColor = ModeColors.pillTextForAction("FAKE", isDark)
                                                            )
                                                        }
                                                        if (wifiBlocked && mobileBlocked) {
                                                            SoftPill(
                                                                text = "已禁网",
                                                                bg = ModeColors.pillBgFor(PermMode.DENY, isDark),
                                                                textColor = ModeColors.pillTextFor(PermMode.DENY, isDark)
                                                            )
                                                        } else if (wifiBlocked) {
                                                            SoftPill(
                                                                text = "禁 Wi-Fi",
                                                                bg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                                                                textColor = ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                                                            )
                                                        } else if (mobileBlocked) {
                                                            SoftPill(
                                                                text = "禁流量",
                                                                bg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                                                                textColor = ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                                                            )
                                                        }
                                                        if (trackerDomainCount > 0) {
                                                            SoftPill(
                                                                text = "黑洞 $trackerDomainCount 域",
                                                                bg = PermPalette.errorContainer(isDark),
                                                                textColor = PermPalette.errorText(isDark)
                                                            )
                                                        }
                                                    }
                                                } else {
                                                    Text(
                                                        text = app.pkg,
                                                        style = MonoStyle.copy(fontSize = 11.5.sp),
                                                        color = PermPalette.textSecondary(isDark),
                                                        maxLines = 1,
                                                        overflow = TextOverflow.Ellipsis
                                                    )
                                                }
                                            }

                                            if (!multiSelectMode) {
                                                Icon(
                                                    imageVector = PermIcons.ChevronRight,
                                                    contentDescription = null,
                                                    tint = PermPalette.textSecondary(isDark).copy(alpha = 0.5f),
                                                    modifier = Modifier.size(16.dp)
                                                )
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    }
                } else {
                    // MODE 1: BY PERMISSION
                    Column(modifier = Modifier.fillMaxSize()) {
                        BentoCard(
                            modifier = Modifier.padding(horizontal = 16.dp),
                            contentPadding = PaddingValues(14.dp),
                            onClick = { showPermPickerSheet = true }
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TintedIconBox(
                                    icon = PermIcons.iconForOp(selectedSpec.op),
                                    tint = accent,
                                    bg = PermPalette.accentSoft(isDark),
                                    size = 38.dp,
                                    cornerRadius = 11.dp
                                )
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = selectedSpec.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        fontWeight = FontWeight.Bold,
                                        color = PermPalette.textPrimary(isDark),
                                        maxLines = 1
                                    )
                                    Text(
                                        text = selectedSpec.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PermPalette.textSecondary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                SoftPill(
                                    text = "切换 ›",
                                    bg = PermPalette.accentSoft(isDark),
                                    textColor = accent
                                )
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        CleanSearchBar(
                            value = permAppQuery,
                            onValueChange = { permAppQuery = it },
                            placeholder = "搜索应用",
                            modifier = Modifier.padding(horizontal = 16.dp)
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 20.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "${matchingPermApps.size} 款应用",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = PermPalette.textSecondary(isDark)
                                )
                                if (declaredThirdPartyCount > 0) {
                                    Text(
                                        text = if (permOnlyDeclared) "仅看已申请 ✓" else "筛选已申请 ($declaredThirdPartyCount)",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = if (permOnlyDeclared) accent else PermPalette.textSecondary(isDark),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { permOnlyDeclared = !permOnlyDeclared }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                            Text(
                                text = "批量设置 ▾",
                                style = MaterialTheme.typography.labelLarge,
                                color = accent,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(6.dp))
                                    .clickable(enabled = matchingPermApps.isNotEmpty()) {
                                        showPermBulkSheet = true
                                    }
                                    .padding(horizontal = 4.dp, vertical = 2.dp)
                            )
                        }

                        if (matchingPermApps.isEmpty()) {
                            EmptyStatePanel(
                                icon = PermIcons.Filter,
                                title = "当前筛选下没有应用",
                                subtitle = if (permOnlyDeclared) "可关闭「仅看已申请」查看全部第三方应用" else "尝试清空搜索词",
                                actionLabel = if (permOnlyDeclared) "显示全部应用" else null,
                                onAction = { permOnlyDeclared = false }
                            )
                        } else {
                            LazyColumn(
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = navBottom + 108.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                items(matchingPermApps, key = { "${selectedSpec.op}:${it.pkg}" }) { app ->
                                    val currentMode = state.config.appRules[app.pkg]?.get(selectedSpec.op) ?: PermMode.DEFAULT
                                    val isDeclared = selectedSpec.isDeclaredIn(app.declaredPermissions)

                                    BentoCard(
                                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                                        onClick = { editingPermApp = app }
                                    ) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                                        ) {
                                            AppIconBadge(pkg = app.pkg, size = 38.dp)
                                            Column(modifier = Modifier.weight(1f)) {
                                                Text(
                                                    text = app.label,
                                                    style = MaterialTheme.typography.titleMedium,
                                                    color = PermPalette.textPrimary(isDark),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                                if (isDeclared) {
                                                    Text(
                                                        text = "应用已申请",
                                                        style = MaterialTheme.typography.bodySmall,
                                                        color = PermPalette.textSecondary(isDark)
                                                    )
                                                }
                                            }
                                            SoftPill(
                                                text = currentMode.label,
                                                bg = ModeColors.pillBgFor(currentMode, isDark),
                                                textColor = ModeColors.pillTextFor(currentMode, isDark),
                                                leadingDot = currentMode != PermMode.DEFAULT
                                            )
                                            Icon(
                                                imageVector = PermIcons.ChevronRight,
                                                contentDescription = null,
                                                tint = PermPalette.textSecondary(isDark).copy(alpha = 0.5f),
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Floating Multi-Select Action Bar above PorcelainBottomDock
        AnimatedVisibility(
            visible = viewMode == 0 && multiSelectMode && selectedPkgs.isNotEmpty(),
            enter = slideInVertically { it } + fadeIn(),
            exit = slideOutVertically { it } + fadeOut(),
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 90.dp, start = 16.dp, end = 16.dp)
        ) {
            BentoCard(contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "已选择 ${selectedPkgs.size} 款应用",
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold,
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "选择一个模板批量生效",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                    Spacer(Modifier.width(10.dp))
                    PrimaryPillButton(
                        text = "套用模板",
                        onClick = { showBatchTemplateSheet = true },
                        modifier = Modifier.width(118.dp)
                    )
                }
            }
        }
    }

    // Batch Template Picker Sheet
    if (showBatchTemplateSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val eligibleTargets = selectedPkgs.filterNot {
            PermCatalog.isFrameworkExcludedFromBulk(it) || it in state.config.whitelistPackages
        }
        val skippedCount = (selectedPkgs.size - eligibleTargets.size).coerceAtLeast(0)
        ModalBottomSheet(
            onDismissRequest = { showBatchTemplateSheet = false },
            sheetState = sheetState,
            containerColor = PermPalette.glassSheet(isDark),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f))
            }
        ) {
            EnableSheetWindowBlur()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "套用模板（${eligibleTargets.size} 款应用）",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = if (skippedCount > 0) {
                            "只收紧模板内权限，不提前点允许（已自动跳过 $skippedCount 个核心框架/白名单应用）。"
                        } else {
                            "只收紧模板内权限，不会替未授权应用提前点允许。"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                GroupedSection {
                    state.allTemplates.forEachIndexed { idx, tpl ->
                        SettingsRow(
                            title = tpl.name,
                            subtitle = tpl.description,
                            trailingText = "${tpl.rules.size} 项",
                            showChevron = true,
                            onClick = {
                                showBatchTemplateSheet = false
                                multiSelectMode = false
                                selectedPkgs = emptySet()
                                if (eligibleTargets.isNotEmpty()) {
                                    onBatchApplyTemplate(tpl, eligibleTargets)
                                }
                            }
                        )
                        if (idx < state.allTemplates.lastIndex) HairlineDivider()
                    }
                }
            }
        }
    }

    // Categorized Permission Picker Sheet
    if (showPermPickerSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { showPermPickerSheet = false },
            sheetState = sheetState,
            containerColor = PermPalette.glassSheet(isDark),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f))
            }
        ) {
            EnableSheetWindowBlur()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Text(
                    text = "选择权限",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark),
                    modifier = Modifier.padding(horizontal = 4.dp)
                )

                PermCategory.entries.forEach { cat ->
                    val specs = PermCatalog.ALL_SPECS.filter { it.category == cat }
                    GroupedSection(title = cat.label) {
                        specs.forEachIndexed { idx, spec ->
                            val isSelected = spec.op == selectedSpec.op
                            val countOnOp = thirdPartyApps.count {
                                val m = state.config.appRules[it.pkg]?.get(spec.op) ?: PermMode.DEFAULT
                                m.isRestricted
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 50.dp)
                                    .clickable {
                                        selectedSpecOp = spec.op
                                        permOnlyDeclared = spec.androidPermission != null
                                        showPermPickerSheet = false
                                    }
                                    .padding(horizontal = 16.dp, vertical = 11.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = PermIcons.iconForOp(spec.op),
                                    contentDescription = null,
                                    tint = if (isSelected) accent else PermPalette.textSecondary(isDark),
                                    modifier = Modifier.size(19.dp)
                                )
                                Text(
                                    text = spec.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (isSelected) accent else PermPalette.textPrimary(isDark),
                                    modifier = Modifier.weight(1f)
                                )
                                if (countOnOp > 0) {
                                    Text(
                                        text = "$countOnOp 已控",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PermPalette.textSecondary(isDark)
                                    )
                                }
                                if (isSelected) {
                                    Icon(
                                        imageVector = PermIcons.Check,
                                        contentDescription = null,
                                        tint = accent,
                                        modifier = Modifier.size(18.dp)
                                    )
                                }
                            }
                            if (idx < specs.lastIndex) HairlineDivider(startIndent = 47.dp)
                        }
                    }
                }
            }
        }
    }

    // By-Permission Bulk Sheet
    if (showPermBulkSheet) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        val targets = matchingPermApps
            .filterNot {
                PermCatalog.isFrameworkExcludedFromBulk(it.pkg) ||
                    it.pkg in state.config.whitelistPackages
            }
            .map { it.pkg }
        val skippedCount = (matchingPermApps.size - targets.size).coerceAtLeast(0)
        ModalBottomSheet(
            onDismissRequest = { showPermBulkSheet = false },
            sheetState = sheetState,
            containerColor = PermPalette.glassSheet(isDark),
            dragHandle = {
                BottomSheetDefaults.DragHandle(color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f))
            }
        ) {
            EnableSheetWindowBlur()
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 16.dp)
                    .padding(bottom = 20.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Column(
                    modifier = Modifier.padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = "批量设置「${selectedSpec.label}」",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = if (skippedCount > 0) {
                            "对当前列表中的 ${targets.size} 款应用统一生效（已自动跳过 $skippedCount 个核心框架/白名单应用）。"
                        } else {
                            "对当前列表中的 ${targets.size} 款应用统一生效。"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                GroupedSection {
                    SettingsRow(
                        title = "全部设为允许",
                        subtitle = "本软件放行（系统未授权时仍会先询问）",
                        onClick = {
                            showPermBulkSheet = false
                            onApplyOpToApps(selectedSpec, PermMode.ALLOW, targets)
                        }
                    )
                    HairlineDivider()
                    SettingsRow(
                        title = "全部设为仅前台",
                        subtitle = "退到后台自动拦截",
                        onClick = {
                            showPermBulkSheet = false
                            onApplyOpToApps(selectedSpec, PermMode.FOREGROUND, targets)
                        }
                    )
                    HairlineDivider()
                    SettingsRow(
                        title = "全部设为返回空",
                        subtitle = "静默给空数据，不触发弹窗死循环与闪退",
                        onClick = {
                            showPermBulkSheet = false
                            onApplyOpToApps(selectedSpec, PermMode.IGNORE, targets)
                        }
                    )
                    HairlineDivider()
                    SettingsRow(
                        title = "全部设为拒绝",
                        subtitle = "彻底拒绝，并撤回已授权的系统运行时权限",
                        onClick = {
                            showPermBulkSheet = false
                            onApplyOpToApps(selectedSpec, PermMode.DENY, targets)
                        }
                    )
                    HairlineDivider()
                    SettingsRow(
                        title = "全部恢复默认",
                        subtitle = "清除规则，跟随系统原设置",
                        onClick = {
                            showPermBulkSheet = false
                            onApplyOpToApps(selectedSpec, PermMode.DEFAULT, targets)
                        }
                    )
                }
            }
        }
    }

    val targetApp = editingPermApp
    if (targetApp != null) {
        val currentMode = state.config.appRules[targetApp.pkg]?.get(selectedSpec.op) ?: PermMode.DEFAULT
        ModeOptionSheet(
            title = "${targetApp.label} · ${selectedSpec.label}",
            subtitle = selectedSpec.description,
            currentMode = currentMode,
            onSelectMode = { newMode -> onSetPermForApp(targetApp.pkg, selectedSpec, newMode) },
            extraActionLabel = "打开该应用完整权限",
            onExtraAction = { onOpenApp(targetApp.pkg) },
            onDismiss = { editingPermApp = null }
        )
    }
}

@Composable
private fun BentoModeSwitcher(
    selectedIndex: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val items = listOf("按应用", "按权限")
    val outerShape = RoundedCornerShape(50)

    val glassBg = if (isDark) Color(0xFF1B2236).copy(alpha = 0.62f) else Color.White.copy(alpha = 0.68f)
    val glassBorder = if (isDark) Color.White.copy(alpha = 0.16f) else Color.White.copy(alpha = 0.88f)

    Row(
        modifier = modifier
            .clip(outerShape)
            .background(glassBg, outerShape)
            .border(1.dp, glassBorder, outerShape)
            .padding(4.dp),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        items.forEachIndexed { idx, label ->
            val selected = selectedIndex == idx
            val segInteraction = remember { MutableInteractionSource() }
            Box(
                modifier = Modifier
                    .weight(1f)
                    .liquidPressScale(segInteraction)
                    .clip(RoundedCornerShape(50))
                    .background(if (selected) accent else Color.Transparent)
                    .clickable(
                        interactionSource = segInteraction,
                        indication = null,
                        onClick = { onSelect(idx) }
                    )
                    .padding(vertical = 9.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = label,
                    style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                    color = if (selected) Color.White else PermPalette.textSecondary(isDark),
                    maxLines = 1
                )
            }
        }
    }
}
