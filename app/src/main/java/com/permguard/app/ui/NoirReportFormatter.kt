package com.permguard.app.ui

import com.permguard.app.noir.ScanSummary
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun formatScanTime(tsMs: Long): String {
    if (tsMs <= 0L) return "—"
    val diffMin = ((System.currentTimeMillis() - tsMs) / 60_000L).coerceAtLeast(0L)
    return when {
        diffMin < 1L -> "刚刚"
        diffMin < 60L -> "${diffMin} 分钟前"
        diffMin < 24L * 60L -> "${diffMin / 60L} 小时前"
        else -> SimpleDateFormat("MM-dd HH:mm", Locale.getDefault()).format(Date(tsMs))
    }
}

internal fun buildNoirReportText(summary: ScanSummary): String = buildString {
    val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.getDefault())
    appendLine("PermGuard 隐私扫描报告（NOIR）")
    appendLine("扫描时间：${fmt.format(Date(summary.scannedAtMillis))}")
    appendLine(
        "检查安装包 ${summary.totalPackagesOnDevice} 款 · 联网敏感应用 ${summary.candidatePackages} 款 · " +
            "高风险 ${summary.highRiskCount} 款 · 追踪域名 ${summary.uniqueTrackerDomains.size} 个"
    )
    appendLine()
    appendLine("【风险最高的应用】")
    summary.apps.sortedByDescending { it.score }.take(15).forEachIndexed { i, app ->
        appendLine(
            "${i + 1}. ${app.appName}（${app.pkg}）${app.score} 分 · ${app.category.label} · " +
                "SDK ${app.trackerSdks.size} · 追踪域名 ${app.trackerHosts.size}"
        )
        if (app.trackerSdks.isNotEmpty()) {
            appendLine("   SDK：${app.trackerSdks.take(8).joinToString("、")}")
        }
    }
    if (summary.uniqueTrackerDomains.isNotEmpty()) {
        appendLine()
        appendLine("【追踪域名（前 40 个）】")
        summary.uniqueTrackerDomains.take(40).forEach { appendLine("· $it") }
    }
    appendLine()
    append("由 PermGuard 本机离线生成：https://github.com/Felix-Jung/PermGuard")
}
