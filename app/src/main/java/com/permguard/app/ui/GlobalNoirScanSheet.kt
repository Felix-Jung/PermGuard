package com.permguard.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
import com.permguard.app.model.PermCatalog
import com.permguard.app.noir.AppAuditResult
import com.permguard.app.noir.RiskThresholds

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GlobalNoirScanSheet(
    state: MainUiState,
    onStartScan: () -> Unit,
    onBatchBlockTrackers: (List<AppAuditResult>) -> Unit,
    onOpenApp: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val summary = state.noirSummary
    val scanning = state.noirScanning
    val progress = state.noirProgress

    // 0: 全部, 1: 高风险, 2: 含追踪域名
    var filterIdx by remember { mutableIntStateOf(0) }

    val allApps = summary?.apps.orEmpty()
    val highRiskApps = remember(allApps) { allApps.filter { it.score >= RiskThresholds.HIGH_RISK_SCORE } }
    val trackerApps = remember(allApps) { allApps.filter { it.trackerHosts.isNotEmpty() } }
    val eligibleBatchApps = remember(trackerApps, state.config.whitelistPackages) {
        trackerApps.filterNot {
            PermCatalog.isFrameworkExcludedFromBulk(it.pkg) || it.pkg in state.config.whitelistPackages
        }
    }
    val displayedApps = remember(allApps, highRiskApps, trackerApps, filterIdx) {
        when (filterIdx) {
            1 -> highRiskApps
            2 -> trackerApps
            else -> allApps
        }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = PermPalette.glassSheet(isDark),
        dragHandle = { BottomSheetDefaults.DragHandle(color = PermPalette.mutedText(isDark).copy(alpha = 0.45f)) }
    ) {
        EnableSheetWindowBlur()
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding(),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "noir_header") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "全机隐私扫描（NOIR）",
                            style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.Bold),
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "静态扫描全机 APK 追踪 SDK、上报域名与风险评分",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    SoftPill(
                        text = if (scanning) "扫描中…" else if (summary == null) "开始扫描" else "重新扫描",
                        bg = if (scanning) PermPalette.cardHigh(isDark) else accent,
                        textColor = if (scanning) PermPalette.textSecondary(isDark) else Color.White,
                        onClick = if (scanning) null else onStartScan
                    )
                }
            }

            if (scanning) {
                item(key = "noir_progress") {
                    InsetTile(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                modifier = Modifier.weight(1f),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(16.dp),
                                    strokeWidth = 2.dp,
                                    color = accent
                                )
                                Text(
                                    text = if (progress != null) {
                                        "正在分析 ${progress.current}/${progress.total}：${progress.currentPackage}"
                                    } else {
                                        "正在收集待扫描应用…"
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PermPalette.textPrimary(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (progress != null && progress.total > 0) {
                                Text(
                                    text = "${(progress.current * 100 / progress.total).coerceIn(0, 100)}%",
                                    style = MonoStyle.copy(fontSize = 12.sp, fontWeight = FontWeight.Bold),
                                    color = accent
                                )
                            }
                        }
                        if (progress != null && progress.total > 0) {
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(
                                progress = { (progress.current.toFloat() / progress.total.toFloat()).coerceIn(0f, 1f) },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(5.dp)
                                    .clip(RoundedCornerShape(999.dp)),
                                color = accent,
                                trackColor = PermPalette.card(isDark)
                            )
                        }
                    }
                }
            }

            if (summary != null) {
                item(key = "noir_kpis") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        NoirKpiTile(
                            label = "已扫候选",
                            value = "${summary.candidatePackages}",
                            valueColor = PermPalette.textPrimary(isDark),
                            modifier = Modifier.weight(1f)
                        )
                        NoirKpiTile(
                            label = "高风险",
                            value = "${summary.highRiskCount}",
                            valueColor = if (summary.highRiskCount > 0) PermPalette.errorText(isDark) else PermPalette.successText(isDark),
                            modifier = Modifier.weight(1f)
                        )
                        NoirKpiTile(
                            label = "追踪域名",
                            value = "${summary.uniqueTrackerDomains.size}",
                            valueColor = if (summary.uniqueTrackerDomains.isNotEmpty()) PermPalette.warningText(isDark) else PermPalette.successText(isDark),
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (eligibleBatchApps.isNotEmpty() && !scanning) {
                    item(key = "noir_batch_cta") {
                        Button(
                            onClick = { onBatchBlockTrackers(eligibleBatchApps) },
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
                                text = "一键拦截全部追踪域名（${eligibleBatchApps.size} 款）",
                                style = MaterialTheme.typography.labelLarge
                            )
                        }
                    }
                }

                item(key = "noir_filters") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        QuietChip(
                            label = "全部 (${allApps.size})",
                            selected = filterIdx == 0,
                            onClick = { filterIdx = 0 }
                        )
                        QuietChip(
                            label = "高风险 (${highRiskApps.size})",
                            selected = filterIdx == 1,
                            onClick = { filterIdx = 1 }
                        )
                        QuietChip(
                            label = "含追踪域名 (${trackerApps.size})",
                            selected = filterIdx == 2,
                            onClick = { filterIdx = 2 }
                        )
                    }
                }

                item(key = "noir_scope_note") {
                    Text(
                        text = "提示：静态扫描无需 Xposed 作用域；如需对某应用启用实时追踪域名黑洞，请在 LSPosed/Vector 中按需勾选该应用。点击下方应用可直达详情并查看完整报告。",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                if (displayedApps.isEmpty()) {
                    item(key = "noir_empty_filtered") {
                        InsetTile(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                            Text(
                                text = if (scanning) "正在扫描中，稍候出现结果…" else "当前筛选下暂无应用",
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

                        InsetTile(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onDismiss()
                                    onOpenApp(audit.pkg)
                                },
                            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                AppIconBadge(
                                    pkg = audit.pkg,
                                    size = 38.dp
                                )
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
                                        if (isBlocked) {
                                            SoftPill(
                                                text = "已拦截",
                                                bg = PermPalette.successContainer(isDark),
                                                textColor = PermPalette.successText(isDark)
                                            )
                                        }
                                    }
                                    Text(
                                        text = "${audit.category.label} · ${audit.trackerSdks.size} 个 SDK · ${audit.trackerHosts.size} 个追踪域名",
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
            } else if (!scanning) {
                item(key = "noir_intro") {
                    InsetTile(modifier = Modifier.fillMaxWidth(), contentPadding = PaddingValues(16.dp)) {
                        Text(
                            text = "点击右上角「开始扫描」，将在本机离线解析所有含敏感权限且可联网的 APK（无需上传任何数据），自动识别追踪 SDK、上报域名与暴露风险。",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                }
            }

            item(key = "noir_bottom_space") {
                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun NoirKpiTile(
    label: String,
    value: String,
    valueColor: Color,
    modifier: Modifier = Modifier
) {
    val isDark = LocalIsDarkTheme.current
    InsetTile(
        modifier = modifier,
        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp)
    ) {
        Text(
            text = value,
            style = MonoStyle.copy(fontSize = 18.sp, fontWeight = FontWeight.Bold),
            color = valueColor,
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = PermPalette.textSecondary(isDark),
            maxLines = 1
        )
    }
}
