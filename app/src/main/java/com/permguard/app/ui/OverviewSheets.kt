package com.permguard.app.ui

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.R
import com.permguard.app.data.PlaceInfo
import com.permguard.app.data.PlaceNameResolver
import com.permguard.app.data.UndoEntry
import com.permguard.app.model.InstalledAppInfo
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermMode
import com.permguard.app.model.PermTemplate
import com.permguard.app.root.ActiveBackend
import com.permguard.app.root.CapabilitySnapshot
import com.permguard.app.root.PrivilegeMode
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.abs

// Overview bottom sheets: hardening preview and welcome setup (split from OverviewScreen.kt).

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun HardeningPreviewSheet(
    state: MainUiState,
    onApply: (PermTemplate, List<String>) -> Unit,
    onDismiss: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    val allTemplates = state.allTemplates
    var selectedTemplateId by remember(state.config.autoTemplateId) {
        mutableStateOf(
            allTemplates.firstOrNull { it.id == state.config.autoTemplateId }?.id
                ?: allTemplates.firstOrNull()?.id
                ?: PermCatalog.BUILT_IN_TEMPLATES.first().id
        )
    }
    val previewTemplate = remember(allTemplates, selectedTemplateId) {
        allTemplates.firstOrNull { it.id == selectedTemplateId }
            ?: PermCatalog.BUILT_IN_TEMPLATES.first()
    }

    val appDiffs = remember(state.thirdPartyApps, state.config.appRules, state.config.whitelistPackages, previewTemplate) {
        state.thirdPartyApps
            .filterNot { PermCatalog.isFrameworkExcludedFromBulk(it.pkg) || it.pkg in state.config.whitelistPackages }
            .mapNotNull { app ->
                val existing = state.config.appRules[app.pkg].orEmpty()
                val changes = previewTemplate.rules.entries.mapNotNull { (op, targetMode) ->
                    val currentMode = existing[op] ?: PermMode.DEFAULT
                    if (currentMode != targetMode) Triple(op, currentMode, targetMode) else null
                }
                if (changes.isEmpty()) null else AppHardeningDiff(app, changes)
            }
    }

    var uncheckedPkgs by remember(previewTemplate.id, appDiffs) { mutableStateOf(setOf<String>()) }
    var expandedPkgs by remember(previewTemplate.id) { mutableStateOf(setOf<String>()) }

    val selectedDiffs = remember(appDiffs, uncheckedPkgs) {
        appDiffs.filter { it.app.pkg !in uncheckedPkgs }
    }
    val totalRuleChanges = remember(selectedDiffs) {
        selectedDiffs.sumOf { it.changes.size }
    }
    val allChecked = appDiffs.isNotEmpty() && selectedDiffs.size == appDiffs.size

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Text(
                        text = "确认一键加固",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = if (appDiffs.isEmpty()) {
                            "套用模板「${previewTemplate.name}」· 无需变动"
                        } else {
                            "套用模板「${previewTemplate.name}」· 将变动 ${selectedDiffs.size} 款应用、共 $totalRuleChanges 项规则"
                        },
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }

                if (appDiffs.isNotEmpty()) {
                    SoftPill(
                        text = if (allChecked) "全不选" else "全选",
                        bg = PermPalette.accentSoft(isDark),
                        textColor = accent,
                        onClick = {
                            uncheckedPkgs = if (allChecked) {
                                appDiffs.map { it.app.pkg }.toSet()
                            } else {
                                emptySet()
                            }
                        }
                    )
                }
            }

            // Quick template selector so user can inspect diffs for other templates too
            if (allTemplates.size > 1) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    allTemplates.forEach { tpl ->
                        QuietChip(
                            label = tpl.name,
                            selected = tpl.id == previewTemplate.id,
                            onClick = { selectedTemplateId = tpl.id }
                        )
                    }
                }
            }

            // Two-layer safety assurance note
            InsetTile(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = PermIcons.ShieldCheck,
                        contentDescription = null,
                        tint = ModeColors.pillTextFor(PermMode.ALLOW, isDark),
                        modifier = Modifier.size(16.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                        Text(
                            text = "仅收紧隐私权限与非运行时权限；不会替未授权的定位/相机/通讯录等提前点允许。",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = PermPalette.textSecondary(isDark)
                        )
                        Text(
                            text = if (state.config.whitelistPackages.isNotEmpty()) {
                                "已自动跳过 Google 框架、系统核心及 ${state.config.whitelistPackages.size} 款个人白名单应用"
                            } else {
                                "已自动跳过 Google 框架与系统核心组件，避免影响依赖软件"
                            },
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                            color = ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                        )
                    }
                }
            }

            if (appDiffs.isEmpty()) {
                BentoCard(contentPadding = PaddingValues(20.dp)) {
                    Column(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        TintedIconBox(
                            icon = PermIcons.ShieldCheck,
                            tint = ModeColors.pillTextFor(PermMode.ALLOW, isDark),
                            bg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                            size = 44.dp,
                            cornerRadius = 14.dp
                        )
                        Text(
                            text = "当前所有第三方应用均已按「${previewTemplate.name}」完成防护，无需变动",
                            style = MaterialTheme.typography.bodyMedium,
                            color = PermPalette.textPrimary(isDark)
                        )
                        Text(
                            text = "你也可以点击上方其他模板（如严格隔离 / 防摇一摇专项）预览差异。",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                }

                PrimaryPillButton(
                    text = "知道了",
                    onClick = onDismiss,
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                // Interactive checklist of EVERY affected app with real rule diffs
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 360.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(appDiffs, key = { it.app.pkg }) { diff ->
                        val isChecked = diff.app.pkg !in uncheckedPkgs
                        val isExpanded = diff.app.pkg in expandedPkgs
                        val inlineSummary = remember(diff.changes) {
                            val head = diff.changes.take(2).joinToString("、") { (op, oldM, newM) ->
                                "${PermCatalog.labelForOp(op)}: ${oldM.label}→${newM.label}"
                            }
                            if (diff.changes.size > 2) "$head 等 ${diff.changes.size} 项" else head
                        }

                        BentoCard(contentPadding = PaddingValues(12.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                // Check toggle
                                Box(
                                    modifier = Modifier
                                        .size(22.dp)
                                        .clip(CircleShape)
                                        .background(if (isChecked) accent else Color.Transparent)
                                        .border(
                                            width = 1.5.dp,
                                            color = if (isChecked) accent else PermPalette.textSecondary(isDark).copy(alpha = 0.45f),
                                            shape = CircleShape
                                        )
                                        .clickable {
                                            uncheckedPkgs = if (isChecked) {
                                                uncheckedPkgs + diff.app.pkg
                                            } else {
                                                uncheckedPkgs - diff.app.pkg
                                            }
                                        },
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

                                AppIconBadge(pkg = diff.app.pkg, size = 34.dp)

                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clickable {
                                            expandedPkgs = if (isExpanded) {
                                                expandedPkgs - diff.app.pkg
                                            } else {
                                                expandedPkgs + diff.app.pkg
                                            }
                                        },
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                                    ) {
                                        Text(
                                            text = diff.app.label,
                                            style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                                            fontWeight = FontWeight.SemiBold,
                                            color = PermPalette.textPrimary(isDark),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false)
                                        )
                                        SoftPill(
                                            text = "${diff.changes.size} 项",
                                            bg = PermPalette.accentSoft(isDark),
                                            textColor = accent
                                        )
                                    }
                                    if (!isExpanded) {
                                        Text(
                                            text = "$inlineSummary ▾",
                                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 12.sp),
                                            color = PermPalette.textSecondary(isDark),
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }

                            AnimatedVisibility(
                                visible = isExpanded,
                                enter = fadeIn() + expandVertically(),
                                exit = fadeOut() + shrinkVertically()
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 8.dp, start = 32.dp),
                                    verticalArrangement = Arrangement.spacedBy(5.dp)
                                ) {
                                    HairlineDivider(startIndent = 0.dp)
                                    diff.changes.forEach { (op, oldM, newM) ->
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                text = PermCatalog.labelForOp(op),
                                                style = MaterialTheme.typography.bodySmall,
                                                color = PermPalette.textPrimary(isDark),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f)
                                            )
                                            Spacer(Modifier.width(8.dp))
                                            Text(
                                                text = "${oldM.label} → ${newM.label}",
                                                style = MaterialTheme.typography.labelSmall,
                                                fontWeight = FontWeight.SemiBold,
                                                color = ModeColors.pillTextFor(newM, isDark),
                                                maxLines = 1
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                // Footer CTA Row
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    SecondaryPillButton(
                        text = "取消",
                        onClick = onDismiss,
                        modifier = Modifier.weight(0.4f)
                    )
                    Button(
                        onClick = {
                            val targets = selectedDiffs.map { it.app.pkg }
                            if (targets.isNotEmpty()) {
                                onApply(previewTemplate, targets)
                            }
                        },
                        enabled = selectedDiffs.isNotEmpty(),
                        shape = RoundedCornerShape(50),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = PermPalette.primaryCtaBg(isDark),
                            contentColor = PermPalette.primaryCtaText(isDark)
                        ),
                        modifier = Modifier
                            .weight(0.6f)
                            .height(46.dp)
                    ) {
                        Text(
                            text = "确认加固 (${selectedDiffs.size} 款)",
                            style = MaterialTheme.typography.labelLarge.copy(fontSize = 14.sp),
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

internal fun openShizukuOrGuide(context: Context) {
    val launchIntent = runCatching {
        context.packageManager.getLaunchIntentForPackage("moe.shizuku.privileged.api")
    }.getOrNull()
    if (launchIntent != null) {
        launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(launchIntent) }
    } else {
        val webIntent = Intent(Intent.ACTION_VIEW, Uri.parse("https://shizuku.rikka.app/"))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        runCatching { context.startActivity(webIntent) }.onFailure {
            Toast.makeText(context, "请先安装并启动 Shizuku 应用", Toast.LENGTH_SHORT).show()
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun WelcomeSetupSheet(
    capabilities: CapabilitySnapshot,
    isRequestingAuth: Boolean,
    onRequestRoot: () -> Unit,
    onRequestShizukuAuth: () -> Unit,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    ModalBottomSheet(
        onDismissRequest = onDismiss,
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
            // Header
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                TintedIconBox(
                    icon = PermIcons.ShieldCheck,
                    tint = accent,
                    bg = PermPalette.accentSoft(isDark),
                    size = 42.dp,
                    cornerRadius = 13.dp
                )
                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "欢迎使用 PermGuard",
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "请选择一种运行方式开始管理权限",
                        style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                        color = PermPalette.textSecondary(isDark)
                    )
                }
            }

            // Option Card 1: Root + System Framework
            BentoCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Root + 系统框架",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark)
                    )
                    SoftPill(
                        text = "推荐 · 完整能力",
                        bg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                        textColor = ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "解锁全部权限管控、返回空、虚拟定位、设备 ID 伪装与断网防火墙。",
                    style = MaterialTheme.typography.bodySmall,
                    color = PermPalette.textSecondary(isDark)
                )
                Spacer(Modifier.height(12.dp))
                if (isRequestingAuth) {
                    InsetTile(
                        modifier = Modifier.fillMaxWidth(),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(16.dp),
                                strokeWidth = 2.dp,
                                color = accent
                            )
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = "正在等待 Root 授权…",
                                style = MaterialTheme.typography.labelLarge,
                                color = PermPalette.textPrimary(isDark)
                            )
                        }
                    }
                } else {
                    PrimaryPillButton(
                        text = "请求 Root 授权",
                        icon = PermIcons.ShieldCheck,
                        onClick = onRequestRoot,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    text = "已在 KernelSU / Magisk 授权但未生效？切回前台会自动刷新",
                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                    color = PermPalette.textSecondary(isDark).copy(alpha = 0.85f)
                )
            }

            // Option Card 2: Shizuku No-Root Mode
            BentoCard(contentPadding = PaddingValues(16.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "Shizuku 免 Root 模式",
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.5.sp),
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark)
                    )
                    SoftPill(
                        text = "免 Root 推荐",
                        bg = PermPalette.accentCyanContainer(isDark),
                        textColor = PermPalette.accentCyan(isDark)
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text = "无需 Root，即可管理 AppOps、冻结应用、防摇一摇与活动统计。",
                    style = MaterialTheme.typography.bodySmall,
                    color = PermPalette.textSecondary(isDark)
                )
                Spacer(Modifier.height(12.dp))
                SecondaryPillButton(
                    text = if (capabilities.shizukuRunning) "授权 Shizuku" else "打开 / 获取 Shizuku",
                    icon = PermIcons.Bolt,
                    onClick = {
                        if (capabilities.shizukuRunning) {
                            onRequestShizukuAuth()
                        } else {
                            openShizukuOrGuide(context)
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Quiet Skip CTA
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 2.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = "暂不授权，先以基础只读模式浏览",
                    style = MaterialTheme.typography.labelLarge,
                    color = PermPalette.textSecondary(isDark),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 14.dp, vertical = 8.dp)
                )
            }
        }
    }
}
