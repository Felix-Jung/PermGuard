package com.permguard.app.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.model.PermCatalog
import com.permguard.app.noir.AppAuditResult
import com.permguard.app.noir.RiskThresholds
import com.permguard.app.noir.ScanSummary
import com.permguard.app.root.ScopeCheckState
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class, ExperimentalMaterial3Api::class)
@Composable
fun NoirScanScreen(
    state: MainUiState,
    onStartScan: () -> Unit,
    onCancelScan: () -> Unit = {},
    onBatchBlockTrackers: (List<AppAuditResult>) -> Unit,
    onBatchDisableTrackers: (List<String>) -> Unit = {},
    onAddAppsToScope: (Collection<String>) -> Unit = {},
    onFullRescan: () -> Unit = {},
    onOpenApp: (String) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val context = LocalContext.current
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
    val summary = state.noirSummary
    val scanning = state.noirScanning
    val progress = state.noirProgress
    val isBusy = state.busyMessage != null

    var query by remember { mutableStateOf("") }
    // 0: 全部, 1: 高风险, 2: 含追踪域名, 3: 系统应用, 4: 第三方, 5: 已拦截
    var filterIdx by remember { mutableIntStateOf(0) }
    var showDomainsExpanded by remember { mutableStateOf(false) }
    var showAllDomains by remember { mutableStateOf(false) }
    var showHistoryExpanded by remember { mutableStateOf(false) }
    var showBatchBlockPreview by remember { mutableStateOf(false) }
    var showBatchDisableConfirm by remember { mutableStateOf(false) }

    val allApps = summary?.apps.orEmpty()
    val activeTrackerPkgs = state.activeTrackerPackages
    val highRiskApps = remember(allApps) { allApps.filter { it.score >= RiskThresholds.HIGH_RISK_SCORE } }
    val trackerApps = remember(allApps) { allApps.filter { it.trackerHosts.isNotEmpty() } }
    val systemApps = remember(allApps) { allApps.filter { it.isSystem } }
    val thirdPartyApps = remember(allApps) { allApps.filterNot { it.isSystem } }
    val blockedApps = remember(allApps, activeTrackerPkgs) {
        allApps.filter { it.pkg in activeTrackerPkgs }
    }
    val missingScopePkgs = remember(activeTrackerPkgs, state.xposedScope) {
        if (!state.xposedScope.canInspect) {
            emptyList()
        } else {
            activeTrackerPkgs
                .filter { !state.xposedScope.contains(it) }
                .sorted()
        }
    }
    val staleApps = remember(state.apps, allApps, summary?.scannedAtMillis) {
        val scannedAt = summary?.scannedAtMillis ?: return@remember emptyList()
        val scannedPkgs = allApps.mapTo(HashSet()) { it.pkg }
        state.apps.filter { it.lastUpdateTime > scannedAt && (!it.isSystem || it.pkg in scannedPkgs) }
    }
    val topSdks = remember(allApps) {
        val counts = HashMap<String, Int>()
        allApps.forEach { app ->
            app.trackerSdks.forEach { sdk ->
                counts[sdk] = (counts[sdk] ?: 0) + 1
            }
        }
        counts.entries
            .sortedByDescending { it.value }
            .take(12)
            .map { it.key to it.value }
    }
    val displayedApps = remember(allApps, highRiskApps, trackerApps, systemApps, thirdPartyApps, blockedApps, filterIdx, query) {
        val base = when (filterIdx) {
            1 -> highRiskApps
            2 -> trackerApps
            3 -> systemApps
            4 -> thirdPartyApps
            5 -> blockedApps
            else -> allApps
        }
        val q = query.trim().lowercase()
        if (q.isEmpty()) base else base.filter { app ->
            app.appName.lowercase().contains(q) ||
                app.pkg.lowercase().contains(q) ||
                app.trackerSdks.any { it.lowercase().contains(q) } ||
                app.trackerHosts.any { it.lowercase().contains(q) }
        }
    }
    val eligibleBatchApps = remember(displayedApps, trackerApps, filterIdx, query, state.config.whitelistPackages) {
        if (filterIdx == 5) {
            emptyList()
        } else {
            val allowSystem = filterIdx == 3
            val source = if (filterIdx == 0 && query.isBlank()) trackerApps else displayedApps.filter { it.trackerHosts.isNotEmpty() }
            source.filterNot {
                (!allowSystem && it.isSystem) ||
                    PermCatalog.isFrameworkExcludedFromBulk(it.pkg) ||
                    it.pkg in state.config.whitelistPackages
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding(),
        contentPadding = PaddingValues(
            start = 16.dp,
            end = 16.dp,
            top = 12.dp,
            bottom = 104.dp + navBottom
        ),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // 1. Page Header
        item(key = "noir_page_header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "隐私扫描",
                        fontSize = 22.sp,
                        lineHeight = 28.sp,
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "NOIR 静态引擎 · 追踪 SDK 与域名黑洞",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                SoftPill(
                    text = if (scanning) "取消扫描" else if (summary == null) "开始扫描" else "增量扫描",
                    bg = if (scanning) PermPalette.errorContainer(isDark) else accent,
                    textColor = if (scanning) PermPalette.errorText(isDark) else Color.White,
                    onClick = if (scanning) onCancelScan else onStartScan
                )
            }
        }

        // 2. Hero Summary Card + Live Progress
        item(key = "noir_hero_card") {
            HeroAmbientGlowBox {
                BentoCard(contentPadding = PaddingValues(18.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = when {
                                    scanning -> "正在离线扫描全机应用"
                                    summary != null -> "全机隐私画像已就绪"
                                    else -> "尚未执行全机隐私扫描"
                                },
                                fontSize = 16.sp,
                                fontWeight = FontWeight.Bold,
                                color = PermPalette.textPrimary(isDark)
                            )
                            Text(
                                text = when {
                                    scanning && progress != null -> {
                                        val label = state.appLabels[progress.currentPackage] ?: progress.currentPackage
                                        "正在解析 ${progress.current}/${progress.total}：$label"
                                    }
                                    summary != null ->
                                        "上次扫描 ${formatScanTime(summary.scannedAtMillis)} · 检查 ${summary.totalPackagesOnDevice} 款安装包 · 筛出 ${summary.candidatePackages} 款联网敏感应用"
                                    else ->
                                        "本机离线解析 DEX 域名与追踪 SDK，不上传任何数据"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = PermPalette.textSecondary(isDark),
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        if (scanning) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(22.dp),
                                strokeWidth = 2.4.dp,
                                color = accent
                            )
                        } else {
                            TintedIconBox(
                                icon = PermIcons.ShieldAlert,
                                tint = if ((summary?.highRiskCount ?: 0) > 0) PermPalette.errorText(isDark) else accent,
                                bg = if ((summary?.highRiskCount ?: 0) > 0) PermPalette.errorContainer(isDark) else PermPalette.accentSoft(isDark),
                                size = 38.dp,
                                cornerRadius = 12.dp
                            )
                        }
                    }

                    if (scanning && progress != null && progress.total > 0) {
                        Spacer(Modifier.height(12.dp))
                        LinearProgressIndicator(
                            progress = { (progress.current.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(6.dp)
                                .clip(RoundedCornerShape(999.dp)),
                            color = accent,
                            trackColor = PermPalette.cardHigh(isDark)
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NoirStatBox(
                            label = "高风险应用",
                            value = "${summary?.highRiskCount ?: 0}",
                            color = if ((summary?.highRiskCount ?: 0) > 0) PermPalette.errorText(isDark) else PermPalette.textPrimary(isDark),
                            modifier = Modifier.weight(1f)
                        )
                        NoirStatBox(
                            label = "追踪域名",
                            value = "${summary?.uniqueTrackerDomains?.size ?: 0}",
                            color = if ((summary?.uniqueTrackerDomains?.size ?: 0) > 0) PermPalette.warningText(isDark) else PermPalette.textPrimary(isDark),
                            modifier = Modifier.weight(1f)
                        )
                        NoirStatBox(
                            label = "已启用黑洞",
                            value = "${activeTrackerPkgs.size}",
                            color = if (activeTrackerPkgs.isNotEmpty()) PermPalette.successText(isDark) else PermPalette.textPrimary(isDark),
                            modifier = Modifier.weight(1f)
                        )
                    }

                    Spacer(Modifier.height(14.dp))

                    if (summary != null && !scanning) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            SoftPill(
                                text = "完整重扫",
                                bg = PermPalette.cardHigh(isDark),
                                textColor = PermPalette.textPrimary(isDark),
                                onClick = onFullRescan
                            )
                            SoftPill(
                                text = "导出报告",
                                bg = PermPalette.cardHigh(isDark),
                                textColor = PermPalette.textPrimary(isDark),
                                onClick = {
                                    val report = buildNoirReportText(summary)
                                    val send = Intent(Intent.ACTION_SEND).apply {
                                        type = "text/plain"
                                        putExtra(Intent.EXTRA_SUBJECT, "PermGuard 隐私扫描报告")
                                        putExtra(Intent.EXTRA_TEXT, report)
                                    }
                                    runCatching {
                                        context.startActivity(Intent.createChooser(send, "导出隐私扫描报告"))
                                    }
                                }
                            )
                        }
                        Spacer(Modifier.height(12.dp))
                    }

                    if (summary == null && !scanning) {
                        Button(
                            onClick = onStartScan,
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
                                imageVector = PermIcons.Search,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text("立即扫描全机隐私风险", style = MaterialTheme.typography.labelLarge)
                        }
                    } else if (filterIdx == 5 && displayedApps.isNotEmpty() && !scanning) {
                        Button(
                            onClick = { showBatchDisableConfirm = true },
                            enabled = !isBusy,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = PermPalette.errorContainer(isDark),
                                contentColor = PermPalette.errorText(isDark)
                            ),
                            elevation = ButtonDefaults.buttonElevation(0.dp, 0.dp)
                        ) {
                            Icon(
                                imageVector = PermIcons.ShieldAlert,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = "批量关闭当前黑洞（${displayedApps.size} 款）",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    } else if (eligibleBatchApps.isNotEmpty() && !scanning) {
                        val batchLabel = when {
                            query.isNotBlank() -> "预览并拦截当前追踪域名（${eligibleBatchApps.size} 款）"
                            filterIdx == 3 -> "预览并拦截系统应用追踪域名（${eligibleBatchApps.size} 款）"
                            filterIdx == 4 -> "预览并拦截第三方追踪域名（${eligibleBatchApps.size} 款）"
                            filterIdx == 1 -> "预览并拦截高风险应用（${eligibleBatchApps.size} 款）"
                            else -> "预览并拦截第三方追踪域名（${eligibleBatchApps.size} 款）"
                        }
                        Button(
                            onClick = { showBatchBlockPreview = true },
                            enabled = !isBusy,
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
                                imageVector = PermIcons.ShieldAlert,
                                contentDescription = null,
                                modifier = Modifier.size(17.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(
                                text = batchLabel,
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }
            }
        }

        // 2a. New / updated apps since last scan
        if (staleApps.isNotEmpty() && !scanning) {
            item(key = "noir_stale_apps") {
                BentoCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${staleApps.size} 款应用在上次扫描后安装或更新",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = PermPalette.textPrimary(isDark)
                            )
                            Text(
                                text = staleApps.take(4).joinToString("、") { it.label } +
                                    if (staleApps.size > 4) " 等" else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = PermPalette.textSecondary(isDark),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SoftPill(
                            text = "增量扫描",
                            bg = accent,
                            textColor = Color.White,
                            onClick = onStartScan
                        )
                    }
                }
            }
        }

        // 2b. Missing Xposed Scope Warning Banner (honest real-state feedback!)
        if (missingScopePkgs.isNotEmpty()) {
            item(key = "noir_missing_scope") {
                BentoCard(contentPadding = PaddingValues(14.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "${missingScopePkgs.size} 款已配黑洞，但未勾作用域",
                                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.Bold),
                                color = PermPalette.warningText(isDark)
                            )
                            Text(
                                text = if (state.xposedScope.cliAvailable) {
                                    "规则已保存；点右侧一键写入 Vector/LSPosed 作用域并重启目标应用即可真生效"
                                } else {
                                    "规则已保存；请前往 LSPosed/Vector 勾选对应应用并重启应用后生效"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = PermPalette.textSecondary(isDark)
                            )
                        }
                        if (state.xposedScope.cliAvailable) {
                            SoftPill(
                                text = "一键加入 (${missingScopePkgs.size})",
                                bg = accent,
                                textColor = Color.White,
                                onClick = { onAddAppsToScope(missingScopePkgs) }
                            )
                        }
                    }
                }
            }
        }

        // 2c. Scan Diff Card (deltas vs previous scan)
        val scanDiff = summary?.lastDiff
        if (scanDiff != null && scanDiff.hasAnyChange && !scanning) {
            item(key = "noir_scan_diff") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    Text(
                        text = "相比上次扫描的变化",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "对比 ${formatScanTime(scanDiff.prevScannedAtMillis)} 的扫描快照",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark)
                    )
                    Spacer(Modifier.height(8.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (scanDiff.newHighRiskApps.isNotEmpty()) {
                            SoftPill(
                                text = "+${scanDiff.newHighRiskApps.size} 款新增高风险",
                                bg = PermPalette.errorContainer(isDark),
                                textColor = PermPalette.errorText(isDark)
                            )
                        }
                        if (scanDiff.newTrackerSdks.isNotEmpty()) {
                            SoftPill(
                                text = "+${scanDiff.newTrackerSdks.size} 个新增 SDK",
                                bg = PermPalette.warningContainer(isDark),
                                textColor = PermPalette.warningText(isDark)
                            )
                        }
                        if (scanDiff.newTrackerDomains.isNotEmpty()) {
                            SoftPill(
                                text = "+${scanDiff.newTrackerDomains.size} 个新增域名",
                                bg = PermPalette.warningContainer(isDark),
                                textColor = PermPalette.warningText(isDark)
                            )
                        }
                        if (scanDiff.removedTrackerDomains.isNotEmpty()) {
                            SoftPill(
                                text = "-${scanDiff.removedTrackerDomains.size} 个减少域名",
                                bg = PermPalette.successContainer(isDark),
                                textColor = PermPalette.successText(isDark)
                            )
                        }
                    }
                    if (scanDiff.newHighRiskApps.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "新增高风险：${scanDiff.newHighRiskApps.take(5).joinToString("、")}",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.errorText(isDark),
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (scanDiff.newTrackerDomains.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            scanDiff.newTrackerDomains.take(10).forEach { host ->
                                SoftPill(
                                    text = "+ $host",
                                    bg = PermPalette.cardHigh(isDark),
                                    textColor = PermPalette.textPrimary(isDark),
                                    onClick = { query = host }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 3. Top Tracker SDKs Breakdown
        if (topSdks.isNotEmpty()) {
            item(key = "noir_sdks") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    Text(
                        text = "高频追踪 / 广告 SDK",
                        fontSize = 15.sp,
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Spacer(Modifier.height(2.dp))
                    Text(
                        text = "点击任一 SDK 可在下方快速筛选包含它的应用",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark)
                    )
                    Spacer(Modifier.height(10.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        topSdks.forEach { (sdk, count) ->
                            val selected = query.equals(sdk, ignoreCase = true)
                            SoftPill(
                                text = "$sdk · $count",
                                bg = if (selected) accent else PermPalette.warningContainer(isDark),
                                textColor = if (selected) Color.White else PermPalette.warningText(isDark),
                                onClick = {
                                    query = if (selected) "" else sdk
                                }
                            )
                        }
                    }
                }
            }
        }

        // 4. Collapsible Unique Tracker Domains Card
        if (summary != null && summary.uniqueTrackerDomains.isNotEmpty()) {
            item(key = "noir_domains") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showDomainsExpanded = !showDomainsExpanded },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "全局追踪域名库（${summary.uniqueTrackerDomains.size}）",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = PermPalette.textPrimary(isDark)
                            )
                            Text(
                                text = "启用实时黑洞后需在 LSPosed/Vector 按需勾选目标应用",
                                style = MaterialTheme.typography.bodySmall,
                                color = PermPalette.textSecondary(isDark),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SoftPill(
                            text = if (showDomainsExpanded) "收起 ▴" else "展开 ▾",
                            bg = PermPalette.accentSoft(isDark),
                            textColor = accent
                        )
                    }
                    if (showDomainsExpanded) {
                        Spacer(Modifier.height(10.dp))
                        val visibleDomains = if (showAllDomains) {
                            summary.uniqueTrackerDomains
                        } else {
                            summary.uniqueTrackerDomains.take(60)
                        }
                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            visibleDomains.forEach { host ->
                                SoftPill(
                                    text = host,
                                    bg = PermPalette.cardHigh(isDark),
                                    textColor = PermPalette.textPrimary(isDark),
                                    onClick = { query = host }
                                )
                            }
                            val hiddenCount = summary.uniqueTrackerDomains.size - 60
                            if (hiddenCount > 0) {
                                SoftPill(
                                    text = if (showAllDomains) "收起列表" else "还有 $hiddenCount 个域名（展开）",
                                    bg = PermPalette.accentSoft(isDark),
                                    textColor = accent,
                                    onClick = { showAllDomains = !showAllDomains }
                                )
                            }
                        }
                    }
                }
            }
        }

        // 5. Search & Filter Chips + App Audit List
        if (summary != null) {
            item(key = "noir_search") {
                CleanSearchBar(
                    value = query,
                    onValueChange = { query = it },
                    placeholder = "搜索应用名、包名、SDK 或域名"
                )
            }

            item(key = "noir_filter_chips") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    QuietChip(label = "全部 (${allApps.size})", selected = filterIdx == 0, onClick = { filterIdx = 0 })
                    QuietChip(label = "高风险 (${highRiskApps.size})", selected = filterIdx == 1, onClick = { filterIdx = 1 })
                    QuietChip(label = "含追踪域名 (${trackerApps.size})", selected = filterIdx == 2, onClick = { filterIdx = 2 })
                    QuietChip(label = "系统应用 (${systemApps.size})", selected = filterIdx == 3, onClick = { filterIdx = 3 })
                    QuietChip(label = "第三方 (${thirdPartyApps.size})", selected = filterIdx == 4, onClick = { filterIdx = 4 })
                    QuietChip(label = "已拦截 (${blockedApps.size})", selected = filterIdx == 5, onClick = { filterIdx = 5 })
                }
            }

            if (displayedApps.isEmpty()) {
                item(key = "noir_empty") {
                    BentoCard(contentPadding = PaddingValues(18.dp)) {
                        Text(
                            text = if (scanning) "正在扫描中，结果会实时更新…" else "当前筛选或搜索下暂无匹配应用",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                }
            } else {
                items(displayedApps, key = { it.pkg }) { audit ->
                    val isHigh = audit.score >= RiskThresholds.HIGH_RISK_SCORE
                    val isMed = audit.score >= RiskThresholds.MEDIUM_RISK_SCORE
                    val isBlocked = audit.pkg in state.config.trackerBlockEnabledPackages &&
                        state.config.trackerBlockedDomains[audit.pkg].orEmpty().isNotEmpty()

                    BentoCard(
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp),
                        onClick = { onOpenApp(audit.pkg) }
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AppIconBadge(pkg = audit.pkg, size = 40.dp)
                            Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = audit.appName,
                                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                                        color = PermPalette.textPrimary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (audit.isSystem) {
                                        SoftPill(
                                            text = "系统",
                                            bg = PermPalette.cardHigh(isDark),
                                            textColor = PermPalette.textSecondary(isDark)
                                        )
                                    }
                                    if (isBlocked) {
                                        val canHook = state.capabilities.canUseSystemHooks
                                        val scopeState = state.xposedScope.stateFor(audit.pkg)
                                        SoftPill(
                                            text = when {
                                                !canHook -> "需框架"
                                                scopeState == ScopeCheckState.IN_SCOPE -> "作用域就绪"
                                                scopeState == ScopeCheckState.MISSING -> "未勾作用域"
                                                else -> "已启用"
                                            },
                                            bg = when {
                                                !canHook -> PermPalette.warningContainer(isDark)
                                                scopeState == ScopeCheckState.IN_SCOPE -> PermPalette.successContainer(isDark)
                                                scopeState == ScopeCheckState.MISSING -> PermPalette.warningContainer(isDark)
                                                else -> PermPalette.accentSoft(isDark)
                                            },
                                            textColor = when {
                                                !canHook -> PermPalette.warningText(isDark)
                                                scopeState == ScopeCheckState.IN_SCOPE -> PermPalette.successText(isDark)
                                                scopeState == ScopeCheckState.MISSING -> PermPalette.warningText(isDark)
                                                else -> accent
                                            }
                                        )
                                    }
                                }
                                Text(
                                    text = "${audit.category.label} · ${audit.trackerSdks.size} SDK · ${audit.trackerHosts.size} 追踪域名",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PermPalette.textSecondary(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            SoftPill(
                                text = "${audit.score}分",
                                bg = when {
                                    isHigh -> PermPalette.errorContainer(isDark)
                                    isMed -> PermPalette.warningContainer(isDark)
                                    else -> PermPalette.successContainer(isDark)
                                },
                                textColor = when {
                                    isHigh -> PermPalette.errorText(isDark)
                                    isMed -> PermPalette.warningText(isDark)
                                    else -> PermPalette.successText(isDark)
                                }
                            )
                        }
                    }
                }
            }
        }

        // 6. Collapsible Scan History Card (last 10 scans)
        val historyList = summary?.history.orEmpty()
        if (historyList.isNotEmpty()) {
            item(key = "noir_scan_history") {
                BentoCard(contentPadding = PaddingValues(16.dp)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { showHistoryExpanded = !showHistoryExpanded },
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "扫描历史（最近 ${historyList.size} 次）",
                                fontSize = 15.sp,
                                fontWeight = FontWeight.Bold,
                                color = PermPalette.textPrimary(isDark)
                            )
                            Text(
                                text = "追踪历次扫描的高风险应用与追踪域名变化趋势",
                                style = MaterialTheme.typography.bodySmall,
                                color = PermPalette.textSecondary(isDark),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        SoftPill(
                            text = if (showHistoryExpanded) "收起 ▴" else "展开 ▾",
                            bg = PermPalette.accentSoft(isDark),
                            textColor = accent
                        )
                    }
                    if (showHistoryExpanded) {
                        Spacer(Modifier.height(10.dp))
                        val histFmt = remember { SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()) }
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            historyList.forEach { entry ->
                                InsetTile(
                                    modifier = Modifier.fillMaxWidth(),
                                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 9.dp)
                                ) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween
                                    ) {
                                        Text(
                                            text = histFmt.format(Date(entry.scannedAtMillis)),
                                            style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.SemiBold),
                                            color = PermPalette.textPrimary(isDark)
                                        )
                                        if (entry.newDomainsCount > 0) {
                                            SoftPill(
                                                text = "+${entry.newDomainsCount} 新域名",
                                                bg = PermPalette.warningContainer(isDark),
                                                textColor = PermPalette.warningText(isDark)
                                            )
                                        }
                                    }
                                    Spacer(Modifier.height(3.dp))
                                    Text(
                                        text = "候选 ${entry.candidatePackages} 款 · 高风险 ${entry.highRiskCount} 款 · ${entry.trackerSdkCount} 个 SDK · ${entry.trackerDomainCount} 个追踪域名",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PermPalette.textSecondary(isDark)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showBatchBlockPreview && eligibleBatchApps.isNotEmpty()) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        var selectedPkgs by remember(eligibleBatchApps) {
            mutableStateOf(eligibleBatchApps.mapTo(LinkedHashSet()) { it.pkg })
        }
        val selectedApps = eligibleBatchApps.filter { it.pkg in selectedPkgs }
        val totalDomains = selectedApps.sumOf { it.trackerHosts.size }
        val includesSystem = selectedApps.any { it.isSystem }

        ModalBottomSheet(
            onDismissRequest = { showBatchBlockPreview = false },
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
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "确认批量拦截追踪域名",
                            style = MaterialTheme.typography.titleLarge,
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "已选 ${selectedApps.size}/${eligibleBatchApps.size} 款应用（共 $totalDomains 条追踪域名），可取消勾选无需拦截的应用；操作支持在设置页一键撤销。",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                    SoftPill(
                        text = if (selectedPkgs.size == eligibleBatchApps.size) "全不选" else "全选",
                        bg = PermPalette.cardHigh(isDark),
                        textColor = PermPalette.textPrimary(isDark),
                        onClick = {
                            selectedPkgs = if (selectedPkgs.size == eligibleBatchApps.size) {
                                LinkedHashSet()
                            } else {
                                eligibleBatchApps.mapTo(LinkedHashSet()) { it.pkg }
                            }
                        }
                    )
                }

                if (includesSystem) {
                    InsetTile(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(12.dp)) {
                        Text(
                            text = "注意：本次包含系统应用。将系统应用加入黑洞与模块作用域可能影响系统推送或云服务，请仔细核对后再确认。",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.warningText(isDark)
                        )
                    }
                }

                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 320.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(eligibleBatchApps, key = { it.pkg }) { app ->
                        val checked = app.pkg in selectedPkgs
                        InsetTile(
                            modifier = Modifier.fillMaxWidth(),
                            onClick = {
                                val next = LinkedHashSet(selectedPkgs)
                                if (checked) next.remove(app.pkg) else next.add(app.pkg)
                                selectedPkgs = next
                            },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(20.dp)
                                        .clip(CircleShape)
                                        .background(if (checked) accent else Color.Transparent)
                                        .border(
                                            1.5.dp,
                                            if (checked) accent else PermPalette.textSecondary(isDark).copy(alpha = 0.45f),
                                            CircleShape
                                        ),
                                    contentAlignment = Alignment.Center
                                ) {
                                    if (checked) {
                                        Icon(
                                            imageVector = PermIcons.Check,
                                            contentDescription = null,
                                            tint = Color.White,
                                            modifier = Modifier.size(12.dp)
                                        )
                                    }
                                }
                                AppIconBadge(pkg = app.pkg, size = 32.dp)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = app.appName,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = PermPalette.textPrimary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = "${app.trackerHosts.size} 个追踪域名 · ${app.trackerSdks.size} 个 SDK",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PermPalette.textSecondary(isDark),
                                        maxLines = 1
                                    )
                                }
                                if (app.isSystem) {
                                    SoftPill(
                                        text = "系统",
                                        bg = PermPalette.warningContainer(isDark),
                                        textColor = PermPalette.warningText(isDark)
                                    )
                                }
                            }
                        }
                    }
                }

                Button(
                    onClick = {
                        showBatchBlockPreview = false
                        onBatchBlockTrackers(selectedApps)
                    },
                    enabled = selectedApps.isNotEmpty() && !isBusy,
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
                    Text(
                        text = "确认拦截已选 ${selectedApps.size} 款应用（$totalDomains 域）",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
            }
        }
    }

    if (showBatchDisableConfirm && filterIdx == 5 && displayedApps.isNotEmpty()) {
        val targetPkgs = displayedApps.map { it.pkg }
        AlertDialog(
            onDismissRequest = { showBatchDisableConfirm = false },
            shape = RoundedCornerShape(20.dp),
            title = { Text("批量关闭追踪黑洞？", fontWeight = FontWeight.Bold) },
            text = {
                Text("将关闭当前列表中的 ${targetPkgs.size} 款应用的追踪域名实时黑洞（已配置的域名清单将保留，随时可重开或在设置页撤销）。")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showBatchDisableConfirm = false
                        onBatchDisableTrackers(targetPkgs)
                    }
                ) {
                    Text(
                        text = "确认关闭",
                        color = PermPalette.errorText(isDark),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showBatchDisableConfirm = false }) {
                    Text("取消")
                }
            }
        )
    }
}

@Composable
private fun NoirStatBox(
    label: String,
    value: String,
    color: Color,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    val shape = RoundedCornerShape(14.dp)
    Column(
        modifier = modifier
            .clip(shape)
            .background(PermPalette.cardHigh(isDark), shape)
            .border(
                0.8.dp,
                if (isDark) Color.White.copy(alpha = 0.12f) else Color.White.copy(alpha = 0.82f),
                shape
            )
            .padding(horizontal = 10.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        Text(
            text = value,
            style = MonoStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
            color = color,
            maxLines = 1
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = PermPalette.textSecondary(isDark),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}
