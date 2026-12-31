package com.permguard.app.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.layout.fillMaxHeight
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.BottomSheetDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.data.PolicyStore
import com.permguard.app.model.InstalledAppInfo
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermCategory
import com.permguard.app.model.PermMode
import com.permguard.app.model.PermSpec
import com.permguard.app.model.PermTemplate
import java.util.UUID

private val TEMPLATE_OP_ORDER_MAP: Map<String, Int> by lazy {
    PermCatalog.ALL_SPECS.mapIndexed { idx, spec -> spec.op to idx }.toMap()
}

@Suppress("UNUSED_PARAMETER")
@Composable
fun TemplatesScreen(
    state: MainUiState,
    onApplyToPackages: (PermTemplate, List<String>) -> Unit,
    onSetAsNewAppTemplate: (String) -> Unit,
    onToggleAutoNewApp: (Boolean, String) -> Unit,
    onToggleStrictBg: (Boolean) -> Unit,
    onSaveCustomTemplate: (PermTemplate) -> Unit,
    onDeleteCustomTemplate: (String) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val navBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()

    var editingTemplate by remember { mutableStateOf<PermTemplate?>(null) }
    var isEditingNew by remember { mutableStateOf(false) }
    var applyPickerTemplate by remember { mutableStateOf<PermTemplate?>(null) }
    var deleteConfirmTemplate by remember { mutableStateOf<PermTemplate?>(null) }
    var restoreBuiltInTarget by remember { mutableStateOf<PermTemplate?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
    ) {
        // Porcelain Bento Top Header + Vibrant Indigo "+ 新增模板" Pill (Screen 2 style)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = "权限模板",
                    style = MaterialTheme.typography.headlineMedium,
                    color = PermPalette.textPrimary(isDark)
                )
                Text(
                    text = "已配置 ${state.allTemplates.size} 套方案 · 不替未授权应用提前允许",
                    style = MaterialTheme.typography.bodySmall,
                    color = PermPalette.textSecondary(isDark),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            val addInteraction = remember { MutableInteractionSource() }
            Surface(
                modifier = Modifier.liquidPressScale(addInteraction),
                shape = RoundedCornerShape(50),
                color = accent,
                shadowElevation = if (isDark) 0.dp else 2.dp
            ) {
                Row(
                    modifier = Modifier
                        .clickable(
                            interactionSource = addInteraction,
                            indication = ripple(color = Color.White),
                            onClick = {
                                isEditingNew = true
                                editingTemplate = PermTemplate(
                                    id = "custom_${UUID.randomUUID().toString().take(8)}",
                                    name = "",
                                    description = "",
                                    builtIn = false,
                                    rules = mapOf(
                                        "GET_INSTALLED_APPS" to PermMode.IGNORE,
                                        "READ_CLIPBOARD" to PermMode.FOREGROUND,
                                        "FINE_LOCATION" to PermMode.FOREGROUND
                                    )
                                )
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Icon(
                        imageVector = PermIcons.Add,
                        contentDescription = "新增模板",
                        tint = Color.White,
                        modifier = Modifier.size(15.dp)
                    )
                    Text(
                        text = "新增模板",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                        color = Color.White,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }

        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(
                start = 16.dp,
                end = 16.dp,
                top = 4.dp,
                bottom = navBottom + 104.dp
            ),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            items(state.allTemplates, key = { it.id }) { tpl ->
                val isNewAppDefault = state.config.autoApplyNewApps && state.config.autoTemplateId == tpl.id
                val isBuiltInModified = tpl.builtIn && PolicyStore.isBuiltInModified(state.config, tpl.id)

                TemplateBentoCard(
                    template = tpl,
                    isNewAppDefault = isNewAppDefault,
                    isBuiltInModified = isBuiltInModified,
                    onToggleNewAppDefault = { enabled ->
                        if (enabled) {
                            onSetAsNewAppTemplate(tpl.id)
                        } else {
                            onToggleAutoNewApp(false, tpl.id)
                        }
                    },
                    onApply = { applyPickerTemplate = tpl },
                    onEdit = {
                        isEditingNew = false
                        editingTemplate = tpl
                    },
                    onFork = {
                        isEditingNew = true
                        val baseName = tpl.name.substringBefore("（").trim().ifBlank { tpl.name.trim().ifBlank { "自定义模板" } }
                        editingTemplate = PermTemplate(
                            id = "custom_${UUID.randomUUID().toString().take(8)}",
                            name = "$baseName 副本",
                            description = tpl.description,
                            builtIn = false,
                            rules = tpl.rules
                        )
                    },
                    onRequestRestoreBuiltIn = { restoreBuiltInTarget = tpl },
                    onRequestDelete = { deleteConfirmTemplate = tpl }
                )
            }
        }
    }

    if (applyPickerTemplate != null) {
        val targetTpl = applyPickerTemplate!!
        ApplyTemplateAppPickerSheet(
            template = targetTpl,
            apps = state.apps,
            managedPackages = state.managedPackages,
            whitelistPackages = state.config.whitelistPackages,
            onDismiss = { applyPickerTemplate = null },
            onConfirmApply = { pkgs ->
                applyPickerTemplate = null
                onApplyToPackages(targetTpl, pkgs)
            }
        )
    }

    if (editingTemplate != null) {
        TemplateEditorBottomSheet(
            initial = editingTemplate!!,
            isNew = isEditingNew,
            onDismiss = { editingTemplate = null },
            onSave = { savedTpl ->
                editingTemplate = null
                onSaveCustomTemplate(savedTpl)
            }
        )
    }

    if (deleteConfirmTemplate != null) {
        val target = deleteConfirmTemplate!!
        AlertDialog(
            onDismissRequest = { deleteConfirmTemplate = null },
            containerColor = PermPalette.card(isDark),
            title = {
                Text(
                    text = "删除模板？",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark)
                )
            },
            text = {
                Text(
                    text = "确认删除「${target.name}」？已套用到应用的权限规则不受影响。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PermPalette.textSecondary(isDark)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deleteConfirmTemplate = null
                        onDeleteCustomTemplate(target.id)
                    }
                ) {
                    Text(
                        text = "删除",
                        color = ModeColors.pillTextFor(PermMode.DENY, isDark),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteConfirmTemplate = null }) {
                    Text("取消", color = PermPalette.textSecondary(isDark))
                }
            }
        )
    }

    if (restoreBuiltInTarget != null) {
        val target = restoreBuiltInTarget!!
        AlertDialog(
            onDismissRequest = { restoreBuiltInTarget = null },
            containerColor = PermPalette.card(isDark),
            title = {
                Text(
                    text = "恢复内置预设？",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark)
                )
            },
            text = {
                Text(
                    text = "将把「${target.name}」恢复为默认规则，已套用到应用的权限不受影响。",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PermPalette.textSecondary(isDark)
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        restoreBuiltInTarget = null
                        onDeleteCustomTemplate(target.id)
                    }
                ) {
                    Text(
                        text = "恢复预设",
                        color = ModeColors.pillTextFor(PermMode.IGNORE, isDark),
                        fontWeight = FontWeight.SemiBold
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { restoreBuiltInTarget = null }) {
                    Text("取消", color = PermPalette.textSecondary(isDark))
                }
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TemplateBentoCard(
    template: PermTemplate,
    isNewAppDefault: Boolean,
    isBuiltInModified: Boolean,
    onToggleNewAppDefault: (Boolean) -> Unit,
    onApply: () -> Unit,
    onEdit: () -> Unit,
    onFork: () -> Unit,
    onRequestRestoreBuiltIn: () -> Unit,
    onRequestDelete: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    var expanded by remember(template.id) { mutableStateOf(false) }

    val (icon, iconTint, iconBg) = remember(template.id, template.builtIn, isDark) {
        templateVisualMeta(template, isDark)
    }

    val ruleSummary = remember(template.rules) {
        val parts = mutableListOf<String>()
        listOf(PermMode.IGNORE, PermMode.FOREGROUND, PermMode.DENY, PermMode.ALLOW).forEach { m ->
            val count = template.rules.values.count { it == m }
            if (count > 0) parts.add("$count 项${m.label}")
        }
        if (template.rules["MOTION_SENSORS"]?.isRestricted == true) {
            parts.add("含防摇一摇")
        }
        if (parts.isEmpty()) "尚未添加规则，点击下方「编辑」配置" else parts.joinToString(" · ")
    }

    val sortedRules = remember(template.rules) {
        template.rules.entries.sortedBy { TEMPLATE_OP_ORDER_MAP[it.key] ?: Int.MAX_VALUE }
    }

    BentoCard(contentPadding = PaddingValues(16.dp)) {
        // Header Row: TintedIconBox + Name & Tags + Right IndigoSwitch (Screen 2 style)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TintedIconBox(
                icon = icon,
                tint = iconTint,
                bg = iconBg,
                size = 38.dp,
                cornerRadius = 11.dp
            )

            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = template.name,
                    style = MaterialTheme.typography.titleMedium.copy(
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold
                    ),
                    color = PermPalette.textPrimary(isDark),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    Text(
                        text = if (template.builtIn) "内置预设" else "自定义",
                        style = MaterialTheme.typography.labelSmall.copy(fontSize = 11.5.sp),
                        color = PermPalette.textSecondary(isDark),
                        modifier = Modifier.align(Alignment.CenterVertically)
                    )
                    if (isNewAppDefault) {
                        SoftPill(
                            text = "新装默认",
                            bg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                            textColor = ModeColors.pillTextFor(PermMode.ALLOW, isDark),
                            leadingDot = true
                        )
                    }
                    if (isBuiltInModified) {
                        SoftPill(
                            text = "已修改",
                            bg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                            textColor = ModeColors.pillTextFor(PermMode.IGNORE, isDark)
                        )
                    }
                }
            }

            IndigoSwitch(
                checked = isNewAppDefault,
                onCheckedChange = onToggleNewAppDefault
            )
        }

        Spacer(Modifier.height(12.dp))

        // Middle InsetTile Strip (Screen 2 soft inset box vibe!)
        InsetTile(
            modifier = Modifier.fillMaxWidth(),
            onClick = if (sortedRules.isNotEmpty()) ({ expanded = !expanded }) else onEdit,
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = ruleSummary,
                    style = MaterialTheme.typography.bodySmall.copy(
                        fontSize = 12.5.sp,
                        fontWeight = FontWeight.Medium
                    ),
                    color = PermPalette.textPrimary(isDark),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )

                if (sortedRules.isNotEmpty()) {
                    Text(
                        text = if (expanded) "收起 ▴" else "查看 ▾",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold,
                        color = accent,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            AnimatedVisibility(
                visible = expanded && sortedRules.isNotEmpty(),
                enter = fadeIn() + expandVertically(),
                exit = fadeOut() + shrinkVertically()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HairlineDivider(startIndent = 0.dp)
                    sortedRules.forEach { (op, mode) ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(7.dp),
                                modifier = Modifier.weight(1f)
                            ) {
                                Icon(
                                    imageVector = PermIcons.iconForOp(op),
                                    contentDescription = null,
                                    tint = PermPalette.textSecondary(isDark),
                                    modifier = Modifier.size(14.dp)
                                )
                                Text(
                                    text = PermCatalog.labelForOp(op),
                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 13.sp),
                                    color = PermPalette.textPrimary(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            Spacer(Modifier.width(8.dp))
                            ModeValueBadge(mode = mode)
                        }
                    }
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Bottom Footer Row (Screen 2 style: left muted info, right colored text actions)
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = "${template.rules.size} 条权限规则",
                style = MaterialTheme.typography.bodySmall,
                color = PermPalette.textSecondary(isDark),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                BentoFooterTextAction(
                    label = "套用",
                    color = accent,
                    fontWeight = FontWeight.SemiBold,
                    onClick = onApply
                )
                BentoFooterTextAction(
                    label = "编辑",
                    color = PermPalette.textPrimary(isDark),
                    onClick = onEdit
                )
                BentoFooterTextAction(
                    label = "复制",
                    color = PermPalette.textSecondary(isDark),
                    onClick = onFork
                )
                if (template.builtIn && isBuiltInModified) {
                    BentoFooterTextAction(
                        label = "恢复",
                        color = ModeColors.pillTextFor(PermMode.IGNORE, isDark),
                        onClick = onRequestRestoreBuiltIn
                    )
                } else if (!template.builtIn) {
                    BentoFooterTextAction(
                        label = "删除",
                        color = ModeColors.pillTextFor(PermMode.DENY, isDark),
                        onClick = onRequestDelete
                    )
                }
            }
        }
    }
}

@Composable
private fun BentoFooterTextAction(
    label: String,
    color: Color,
    fontWeight: FontWeight = FontWeight.Medium,
    onClick: () -> Unit
) {
    val interactionSource = remember { MutableInteractionSource() }
    Text(
        text = label,
        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
        fontWeight = fontWeight,
        color = color,
        maxLines = 1,
        softWrap = false,
        modifier = Modifier
            .liquidPressScale(interactionSource)
            .clip(RoundedCornerShape(8.dp))
            .clickable(
                interactionSource = interactionSource,
                indication = ripple(color = color),
                onClick = onClick
            )
            .padding(horizontal = 7.dp, vertical = 5.dp)
    )
}

private fun templateVisualMeta(
    template: PermTemplate,
    isDark: Boolean
): Triple<ImageVector, Color, Color> = when {
    template.id == "tpl_privacy_balanced" -> Triple(
        PermIcons.ShieldCheck,
        PermPalette.accent(isDark),
        PermPalette.accentSoft(isDark)
    )

    template.id == "tpl_strict_isolation" -> Triple(
        PermIcons.ShieldAlert,
        ModeColors.pillTextFor(PermMode.IGNORE, isDark),
        ModeColors.pillBgFor(PermMode.IGNORE, isDark)
    )

    template.id == "tpl_foreground_only" -> Triple(
        PermIcons.EyeOff,
        ModeColors.pillTextFor(PermMode.ALLOW, isDark),
        ModeColors.pillBgFor(PermMode.ALLOW, isDark)
    )

    template.id == "tpl_anti_shake" -> Triple(
        PermIcons.MotionSensor,
        ModeColors.pillTextForAction("FAKE", isDark),
        ModeColors.pillBgForAction("FAKE", isDark)
    )

    else -> Triple(
        PermIcons.Layers,
        PermPalette.accent(isDark),
        PermPalette.accentSoft(isDark)
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// Porcelain Bento Multi-App Picker Bottom Sheet
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ApplyTemplateAppPickerSheet(
    template: PermTemplate,
    apps: List<InstalledAppInfo>,
    managedPackages: Set<String>,
    whitelistPackages: Set<String>,
    onDismiss: () -> Unit,
    onConfirmApply: (List<String>) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var searchQuery by remember { mutableStateOf("") }
    var showSystem by remember { mutableStateOf(false) }
    val selectedMap = remember(template.id) { mutableStateMapOf<String, Boolean>() }

    val thirdPartyApps = remember(apps, whitelistPackages) {
        apps.filter {
            !it.isSystem &&
                !PermCatalog.isFrameworkExcludedFromBulk(it.pkg) &&
                it.pkg !in whitelistPackages
        }
    }
    val unmanagedThirdPartyApps = remember(thirdPartyApps, managedPackages) {
        thirdPartyApps.filter { it.pkg !in managedPackages }
    }

    val visibleApps = remember(apps, searchQuery, showSystem) {
        val q = searchQuery.trim().lowercase()
        apps.filter { app ->
            (showSystem || !app.isSystem) && (
                q.isEmpty() ||
                    app.label.lowercase().contains(q) ||
                    app.pkg.lowercase().contains(q)
                )
        }
    }

    val selectedCount = selectedMap.count { it.value }
    val allThirdPartySelected = thirdPartyApps.isNotEmpty() &&
        thirdPartyApps.all { selectedMap[it.pkg] == true }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.86f)
                .navigationBarsPadding()
        ) {
            // Screen 3 Modal Header: Cancel | Centered Title | Indigo Pill CTA
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "取消",
                    style = MaterialTheme.typography.titleMedium,
                    color = PermPalette.textSecondary(isDark),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f)
                ) {
                    Text(
                        text = "套用到应用",
                        style = MaterialTheme.typography.titleLarge,
                        color = PermPalette.textPrimary(isDark)
                    )
                    Text(
                        text = "${template.name} · ${template.rules.size} 条规则",
                        style = MaterialTheme.typography.bodySmall,
                        color = PermPalette.textSecondary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                val canConfirm = selectedCount > 0
                val confirmInteraction = remember { MutableInteractionSource() }
                Box(
                    modifier = Modifier
                        .liquidPressScale(confirmInteraction)
                        .clip(RoundedCornerShape(50))
                        .background(if (canConfirm) accent else PermPalette.cardHigh(isDark))
                        .clickable(
                            enabled = canConfirm,
                            interactionSource = confirmInteraction,
                            indication = ripple(color = Color.White),
                            onClick = {
                                val pkgs = selectedMap.filterValues { it }.keys.toList()
                                onConfirmApply(pkgs)
                            }
                        )
                        .padding(horizontal = 14.dp, vertical = 7.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = if (canConfirm) "套用 ($selectedCount)" else "套用",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.sp),
                        color = if (canConfirm) Color.White else PermPalette.textSecondary(isDark)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            CleanSearchBar(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = "搜索应用名或包名",
                modifier = Modifier.padding(horizontal = 16.dp)
            )

            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuietChip(
                    label = if (allThirdPartySelected) "取消全选第三方" else "全选第三方 (${thirdPartyApps.size})",
                    selected = allThirdPartySelected,
                    onClick = {
                        if (allThirdPartySelected) {
                            thirdPartyApps.forEach { selectedMap.remove(it.pkg) }
                        } else {
                            thirdPartyApps.forEach { selectedMap[it.pkg] = true }
                        }
                    }
                )
                if (unmanagedThirdPartyApps.isNotEmpty()) {
                    QuietChip(
                        label = "未配置 (${unmanagedThirdPartyApps.size})",
                        selected = false,
                        onClick = {
                            selectedMap.clear()
                            unmanagedThirdPartyApps.forEach { selectedMap[it.pkg] = true }
                        }
                    )
                }
                QuietChip(
                    label = "含系统",
                    selected = showSystem,
                    onClick = { showSystem = !showSystem }
                )
                if (selectedCount > 0) {
                    QuietChip(
                        label = "清空",
                        selected = false,
                        onClick = { selectedMap.clear() }
                    )
                }
            }

            if (visibleApps.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    EmptyStatePanel(
                        icon = PermIcons.AppGrid,
                        title = "没有匹配的应用",
                        subtitle = "请换个关键词或开启「含系统」"
                    )
                }
            } else {
                LazyColumn(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 20.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(visibleApps, key = { it.pkg }) { app ->
                        val isSelected = selectedMap[app.pkg] == true
                        val isManaged = app.pkg in managedPackages
                        val isWhitelisted = app.pkg in whitelistPackages
                        val isFrameworkCore = remember(app.pkg) {
                            PermCatalog.isFrameworkExcludedFromBulk(app.pkg)
                        }
                        val shape = RoundedCornerShape(18.dp)
                        val borderColor = if (isSelected) accent else PermPalette.border(isDark)

                        val rowInteraction = remember { MutableInteractionSource() }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .liquidPressScale(rowInteraction)
                                .clip(shape)
                                .background(
                                    if (isSelected) PermPalette.accentSoft(isDark) else PermPalette.card(isDark),
                                    shape
                                )
                                .border(if (isSelected) 1.5.dp else 1.dp, borderColor, shape)
                                .clickable(
                                    interactionSource = rowInteraction,
                                    indication = ripple(color = accent),
                                    onClick = {
                                        if (isSelected) selectedMap.remove(app.pkg) else selectedMap[app.pkg] = true
                                    }
                                )
                                .padding(horizontal = 14.dp, vertical = 11.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            AppIconBadge(pkg = app.pkg, size = 36.dp)
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(2.dp)
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Text(
                                        text = app.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PermPalette.textPrimary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f, fill = false)
                                    )
                                    if (isWhitelisted) {
                                        SoftPill(
                                            text = "白名单",
                                            bg = ModeColors.pillBgFor(PermMode.ALLOW, isDark),
                                            textColor = ModeColors.pillTextFor(PermMode.ALLOW, isDark)
                                        )
                                    } else if (isFrameworkCore) {
                                        SoftPill(
                                            text = "核心",
                                            bg = ModeColors.pillBgFor(PermMode.DEFAULT, isDark),
                                            textColor = ModeColors.pillTextFor(PermMode.DEFAULT, isDark)
                                        )
                                    }
                                }
                                Text(
                                    text = when {
                                        isFrameworkCore && !app.isSystem -> "核心框架 · ${app.pkg}"
                                        app.isSystem -> "系统应用 · ${app.pkg}"
                                        isManaged -> "已设规则 · ${app.pkg}"
                                        else -> app.pkg
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PermPalette.textSecondary(isDark),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                            }
                            if (isSelected) {
                                Icon(
                                    imageVector = PermIcons.Check,
                                    contentDescription = "已选中",
                                    tint = accent,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// Porcelain Bento Template Editor Bottom Sheet (Exact Screen 3 Modal Style!)
// ─────────────────────────────────────────────────────────────────────────────

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TemplateEditorBottomSheet(
    initial: PermTemplate,
    isNew: Boolean,
    onDismiss: () -> Unit,
    onSave: (PermTemplate) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    var name by remember(initial) { mutableStateOf(initial.name) }
    var desc by remember(initial) { mutableStateOf(initial.description) }
    var selectedCategory by remember { mutableStateOf(PermCategory.PRIVACY) }
    var editingSpec by remember { mutableStateOf<PermSpec?>(null) }

    val ruleMap = remember(initial) {
        mutableStateMapOf<String, PermMode>().apply { putAll(initial.rules) }
    }

    val categorySpecs = remember(selectedCategory) {
        PermCatalog.ALL_SPECS.filter { it.category == selectedCategory }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        containerColor = PermPalette.glassSheet(isDark),
        contentColor = PermPalette.textPrimary(isDark),
        dragHandle = {
            BottomSheetDefaults.DragHandle(
                color = PermPalette.textSecondary(isDark).copy(alpha = 0.35f)
            )
        }
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .navigationBarsPadding()
        ) {
            // Exact Screen 3 Header: Cancel (left) | Centered Bold Title | Indigo Pill "保存" (right)
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "取消",
                    style = MaterialTheme.typography.titleMedium,
                    color = PermPalette.textSecondary(isDark),
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 6.dp, vertical = 6.dp)
                )

                Text(
                    text = if (isNew) "新建模板" else "编辑模板",
                    style = MaterialTheme.typography.titleLarge,
                    color = PermPalette.textPrimary(isDark)
                )

                val saveInteraction = remember { MutableInteractionSource() }
                Surface(
                    modifier = Modifier.liquidPressScale(saveInteraction),
                    shape = RoundedCornerShape(50),
                    color = accent
                ) {
                    Text(
                        text = "保存",
                        style = MaterialTheme.typography.labelLarge.copy(fontSize = 13.5.sp),
                        color = Color.White,
                        modifier = Modifier
                            .clickable(
                                interactionSource = saveInteraction,
                                indication = ripple(color = Color.White),
                                onClick = {
                                    val cleanName = name.trim().ifEmpty { "自定义模板" }
                                    val cleanDesc = desc.trim().ifEmpty {
                                        "已配置 ${ruleMap.size} 条权限规则"
                                    }
                                    onSave(
                                        initial.copy(
                                            name = cleanName,
                                            description = cleanDesc,
                                            rules = ruleMap.toMap()
                                        )
                                    )
                                }
                            )
                            .padding(horizontal = 16.dp, vertical = 7.dp)
                    )
                }
            }

            Spacer(Modifier.height(12.dp))

            LazyColumn(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                // Card 1: Basic Info BentoCard with soft inset rounded-12dp inputs (Screen 3 style)
                item(key = "editor_basic_info") {
                    BentoCard(contentPadding = PaddingValues(16.dp)) {
                        Text(
                            text = "基础信息",
                            style = MaterialTheme.typography.titleSmall,
                            fontWeight = FontWeight.Bold,
                            color = PermPalette.textPrimary(isDark)
                        )
                        Spacer(Modifier.height(12.dp))
                        BentoInputBlock(
                            label = "模板名称",
                            value = name,
                            onValueChange = { name = it },
                            placeholder = "例如：日常隐私保护"
                        )
                        Spacer(Modifier.height(10.dp))
                        BentoInputBlock(
                            label = "简要说明",
                            value = desc,
                            onValueChange = { desc = it },
                            placeholder = "选填，描述该模板适用场景"
                        )
                    }
                }

                // Card 2: Category Selector using BentoSelectableOptionPill (exact Screen 3 2x2 pill style!)
                item(key = "editor_categories") {
                    BentoCard(contentPadding = PaddingValues(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = "权限分类",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = PermPalette.textPrimary(isDark)
                            )
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Text(
                                    text = "已配置 ${ruleMap.size} 项",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = PermPalette.textSecondary(isDark)
                                )
                                if (ruleMap.isNotEmpty()) {
                                    Text(
                                        text = "清空",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = ModeColors.pillTextFor(PermMode.DENY, isDark),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(6.dp))
                                            .clickable { ruleMap.clear() }
                                            .padding(horizontal = 4.dp, vertical = 2.dp)
                                    )
                                }
                            }
                        }

                        Spacer(Modifier.height(10.dp))

                        val cats = PermCategory.entries
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            cats.chunked(2).forEach { rowCats ->
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    rowCats.forEach { cat ->
                                        val countInCat = PermCatalog.ALL_SPECS
                                            .filter { it.category == cat }
                                            .count { ruleMap.containsKey(it.op) }
                                        val label = if (countInCat > 0) "${cat.label} ($countInCat)" else cat.label
                                        BentoSelectableOptionPill(
                                            label = label,
                                            selected = selectedCategory == cat,
                                            onClick = { selectedCategory = cat },
                                            modifier = Modifier.weight(1f)
                                        )
                                    }
                                }
                            }
                        }

                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = "留「默认」表示该模板不管控此项；点按下方权限可选择策略",
                            style = MaterialTheme.typography.bodySmall,
                            color = PermPalette.textSecondary(isDark)
                        )
                    }
                }

                // Card 3: Grouped Permission Rows inside a clean BentoCard
                item(key = "editor_perm_list_${selectedCategory.name}") {
                    BentoCard(contentPadding = PaddingValues(0.dp)) {
                        categorySpecs.forEachIndexed { index, spec ->
                            val current = ruleMap[spec.op] ?: PermMode.DEFAULT
                            val isActive = current != PermMode.DEFAULT
                            val iconTint = if (isActive) {
                                ModeColors.pillTextFor(current, isDark)
                            } else {
                                PermPalette.textSecondary(isDark)
                            }
                            val iconBg = if (isActive) {
                                ModeColors.pillBgFor(current, isDark)
                            } else {
                                PermPalette.cardHigh(isDark)
                            }

                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .defaultMinSize(minHeight = 58.dp)
                                    .clickable(
                                        interactionSource = remember { MutableInteractionSource() },
                                        indication = ripple(color = accent),
                                        onClick = { editingSpec = spec }
                                    )
                                    .padding(horizontal = 16.dp, vertical = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                TintedIconBox(
                                    icon = PermIcons.iconForOp(spec.op),
                                    tint = iconTint,
                                    bg = iconBg,
                                    size = 34.dp,
                                    cornerRadius = 10.dp
                                )
                                Column(
                                    modifier = Modifier.weight(1f),
                                    verticalArrangement = Arrangement.spacedBy(2.dp)
                                ) {
                                    Text(
                                        text = spec.label,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = PermPalette.textPrimary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    Text(
                                        text = spec.description,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PermPalette.textSecondary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                                SoftPill(
                                    text = current.label,
                                    bg = ModeColors.pillBgFor(current, isDark),
                                    textColor = ModeColors.pillTextFor(current, isDark)
                                )
                            }

                            if (index < categorySpecs.lastIndex) {
                                HairlineDivider(startIndent = 62.dp)
                            }
                        }
                    }
                }
            }
        }
    }

    if (editingSpec != null) {
        val spec = editingSpec!!
        val current = ruleMap[spec.op] ?: PermMode.DEFAULT
        ModeOptionSheet(
            title = spec.label,
            subtitle = spec.description,
            currentMode = current,
            onSelectMode = { next ->
                if (next == PermMode.DEFAULT) {
                    ruleMap.remove(spec.op)
                } else {
                    ruleMap[spec.op] = next
                }
            },
            onDismiss = { editingSpec = null }
        )
    }
}

@Composable
private fun BentoInputBlock(
    label: String,
    value: String,
    onValueChange: (String) -> Unit,
    placeholder: String
) {
    val isDark = LocalIsDarkTheme.current
    val shape = RoundedCornerShape(12.dp)
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = PermPalette.textSecondary(isDark)
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .defaultMinSize(minHeight = 44.dp)
                .clip(shape)
                .background(PermPalette.dialogInputSurface(isDark), shape)
                .padding(horizontal = 13.dp, vertical = 11.dp),
            contentAlignment = Alignment.CenterStart
        ) {
            if (value.isEmpty()) {
                Text(
                    text = placeholder,
                    style = MaterialTheme.typography.bodyMedium,
                    color = PermPalette.textSecondary(isDark).copy(alpha = 0.7f),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            BasicTextField(
                value = value,
                onValueChange = onValueChange,
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(
                    fontSize = 14.5.sp,
                    fontWeight = FontWeight.Medium,
                    color = PermPalette.textPrimary(isDark)
                ),
                cursorBrush = SolidColor(PermPalette.accent(isDark)),
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}
