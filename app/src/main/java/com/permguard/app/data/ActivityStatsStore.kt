package com.permguard.app.data

import android.content.Context
import com.permguard.app.model.PermCatalog
import com.permguard.app.model.PermCategory
import com.permguard.app.model.PermEvent
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit

enum class StatsRange(val label: String, val days: Int) {
    TODAY_24H("今天", 1),
    DAYS_7("7 天", 7),
    DAYS_30("30 天", 30)
}

enum class AttentionKind(val label: String) {
    BACKGROUND_ACCESS("后台敏感行为"),
    FREQUENT_ACCESS("短时反复读取"),
    FREQUENT_DENIED("拒绝后反复尝试")
}

data class AttentionFinding(
    val pkg: String,
    val op: String,
    val kind: AttentionKind,
    val count: Int,
    val message: String
)

data class TrendBucket(
    val label: String,
    val fgCount: Int,
    val bgCount: Int,
    val blockedCount: Int
) {
    val total: Int get() = fgCount + bgCount
}

data class OpCountItem(
    val op: String,
    val label: String,
    val total: Int,
    val bgCount: Int,
    val blockedCount: Int
)

data class CategoryBreakdownItem(
    val category: PermCategory,
    val total: Int,
    val bgCount: Int,
    val blockedCount: Int,
    val ops: List<OpCountItem>
)

data class AppRankItem(
    val pkg: String,
    val total: Int,
    val bgCount: Int,
    val blockedCount: Int,
    val attentionCount: Int,
    val isRoutineSystem: Boolean
)

data class GlobalAnalyticsSnapshot(
    val range: StatsRange,
    val total: Int,
    val fgTotal: Int,
    val bgTotal: Int,
    val blockedTotal: Int,
    val avgPerBucket: Float,
    val peakBucket: Int,
    val trend: List<TrendBucket>,
    val attentionFindings: List<AttentionFinding>,
    val topUserApps: List<AppRankItem>,
    val routineSystemApps: List<AppRankItem>,
    val categoryBreakdown: List<CategoryBreakdownItem>
)

data class AppAnalyticsSnapshot(
    val pkg: String,
    val range: StatsRange,
    val total: Int,
    val fgTotal: Int,
    val bgTotal: Int,
    val blockedTotal: Int,
    val bgBlockedTotal: Int,
    val avgPerBucket: Float,
    val peakBucket: Int,
    val trend: List<TrendBucket>,
    val attentionFindings: List<AttentionFinding>,
    val categoryBreakdown: List<CategoryBreakdownItem>
)

/**
 * Jiumi-inspired Global & Per-App permission activity analytics store (`activity_stats_v2.json`).
 * Persists 30 days of daily per-app × per-op counters and 48 hours of hourly counters,
 * idempotently ingesting live [PermEvent] batches without double-counting across refreshes.
 */
object ActivityStatsStore {

    private const val FILE_NAME_V2 = "activity_stats_v2.json"
    private const val RETENTION_DAYS = 30
    private const val RETENTION_HOURS = 48
    private const val MAX_SEEN_KEYS = 1000
    private const val SLIDING_WINDOW_MS = 60L * 60L * 1000L

    private val HOUR_KEY_FORMATTER: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd-HH")

    private val STRICT_10_OPS = setOf(
        "READ_CLIPBOARD",
        "WRITE_CLIPBOARD",
        "ANDROID_ID",
        "READ_PHONE_STATE"
    )

    private val STRICT_20_OPS = setOf(
        "READ_CONTACTS",
        "WRITE_CONTACTS",
        "READ_CALL_LOG",
        "READ_SMS",
        "RECEIVE_SMS",
        "READ_CALENDAR",
        "GET_INSTALLED_APPS"
    )

    private val ROUTINE_SYSTEM_EXACT = setOf(
        "com.google.android.as",
        "com.google.android.as.oss",
        "com.google.android.gms",
        "com.google.android.gsf",
        "com.google.android.ims",
        "com.google.android.tts",
        "com.google.android.configupdater",
        "com.google.android.captiveportallogin"
    )

    private val ROUTINE_SYSTEM_PREFIXES = listOf(
        "com.android.",
        "com.qualcomm.",
        "com.qti.",
        "vendor.qti.",
        "com.xiaomi.",
        "com.miui.",
        "com.coloros.",
        "com.oplus.",
        "com.oppo.",
        "com.vivo.",
        "com.huawei.",
        "com.samsung.android."
    )

    private val USER_APP_EXCEPTIONS = setOf(
        "com.android.chrome"
    )

    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    @Serializable
    data class DailyActivity(
        val dayKey: String,
        val total: Int = 0,
        val blocked: Int = 0,
        val bgBlocked: Int = 0,
        val appCounts: Map<String, Int> = emptyMap(),
        val opCounts: Map<String, Int> = emptyMap()
    )

    data class PeriodStats(
        val days: Int,
        val total: Int,
        val blocked: Int,
        val bgBlocked: Int,
        val dailySeries: List<DailyActivity>,
        val topApps: List<Pair<String, Int>>,
        val topOps: List<Pair<String, Int>>
    )

    @Serializable
    internal data class StatsState(
        val lastIngestedTs: Long = 0L,
        val seenKeys: List<String> = emptyList(),
        val daily: Map<String, DailyActivity> = emptyMap()
    )

    @Serializable
    internal data class OpCounter(
        val total: Int = 0,
        val bg: Int = 0,
        val blocked: Int = 0,
        val bgBlocked: Int = 0
    ) {
        val fg: Int get() = (total - bg).coerceAtLeast(0)

        fun plus(other: OpCounter): OpCounter = OpCounter(
            total = total + other.total,
            bg = bg + other.bg,
            blocked = blocked + other.blocked,
            bgBlocked = bgBlocked + other.bgBlocked
        )
    }

    @Serializable
    internal data class BucketCounters(
        val apps: Map<String, Map<String, OpCounter>> = emptyMap()
    )

    @Serializable
    internal data class StatsV2State(
        val lastIngestedTs: Long = 0L,
        val seenKeys: List<String> = emptyList(),
        val daily: Map<String, BucketCounters> = emptyMap(),
        val hourly: Map<String, BucketCounters> = emptyMap()
    )

    fun isRoutineSystemPackage(pkg: String): Boolean {
        val trimmed = pkg.trim()
        if (trimmed.isEmpty()) return true
        if (trimmed in USER_APP_EXCEPTIONS) return false
        if (PermCatalog.isFrameworkExcludedFromBulk(trimmed)) return true
        if (trimmed in ROUTINE_SYSTEM_EXACT) return true
        return ROUTINE_SYSTEM_PREFIXES.any { trimmed.startsWith(it) }
    }

    fun attentionThresholdForOp(op: String): Int = when (op) {
        in STRICT_10_OPS -> 10
        in STRICT_20_OPS -> 20
        else -> 60
    }

    fun ingestEvents(context: Context, events: List<PermEvent>, retentionDays: Int = RETENTION_DAYS) {
        val current = loadV2State(context)
        val updated = ingestIntoV2State(current, events, retentionDays = retentionDays)
        if (updated != current) {
            saveV2State(context, updated)
        }
    }

    fun clearStats(context: Context, includeNoirScan: Boolean = true) {
        runCatching {
            val dir = context.applicationContext.filesDir
            File(dir, FILE_NAME_V2).delete()
            File(dir, "$FILE_NAME_V2.tmp").delete()
            File(dir, "activity_stats.json").delete()
            HookEventArchive.clear(context)
            if (includeNoirScan) {
                com.permguard.app.noir.NoirScanStore.clear(context)
            }
        }
    }

    fun getLocalDataSizeBytes(context: Context): Long {
        return runCatching {
            val dir = context.applicationContext.filesDir
            listOf(
                "permguard_config.json",
                "undo_history.json",
                FILE_NAME_V2,
                HookEventArchive.FILE_NAME,
                com.permguard.app.noir.NoirScanStore.FILE_NAME
            ).sumOf { name ->
                val f = File(dir, name)
                if (f.isFile) f.length() else 0L
            }
        }.getOrDefault(0L)
    }

    fun getPeriodStats(context: Context, days: Int = 7): PeriodStats {
        val v2 = loadV2State(context)
        return computePeriodStatsFromV2(v2, days)
    }

    fun getGlobalAnalytics(
        context: Context,
        range: StatsRange,
        recentEvents: List<PermEvent> = emptyList()
    ): GlobalAnalyticsSnapshot {
        val base = loadV2State(context)
        val merged = if (recentEvents.isNotEmpty()) ingestIntoV2State(base, recentEvents) else base
        return computeGlobalAnalytics(merged, range, recentEvents)
    }

    fun getAppAnalytics(
        context: Context,
        pkg: String,
        range: StatsRange,
        recentEvents: List<PermEvent> = emptyList()
    ): AppAnalyticsSnapshot {
        val base = loadV2State(context)
        val merged = if (recentEvents.isNotEmpty()) ingestIntoV2State(base, recentEvents) else base
        return computeAppAnalytics(merged, pkg, range, recentEvents)
    }

    // ------------------------------------------------------------------------
    // Pure V2 Ingestion & Analytics Computation (100% JVM unit-testable)
    // ------------------------------------------------------------------------

    internal fun ingestIntoV2State(
        state: StatsV2State,
        events: List<PermEvent>,
        nowDateTime: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault(),
        retentionDays: Int = RETENTION_DAYS
    ): StatsV2State {
        val safeRetention = retentionDays.coerceIn(7, RETENTION_DAYS)
        val today = nowDateTime.toLocalDate()
        val minKeepDate = today.minusDays((safeRetention - 1).toLong())
        val minKeepHour = nowDateTime.truncatedTo(ChronoUnit.HOURS).minusHours((RETENTION_HOURS - 1).toLong())

        val seenSet = LinkedHashSet(state.seenKeys)
        val dailyMut = LinkedHashMap<String, MutableMap<String, MutableMap<String, OpCounter>>>()
        state.daily.forEach { (dayKey, bucket) ->
            val parsed = runCatching { LocalDate.parse(dayKey) }.getOrNull()
            if (parsed != null && !parsed.isBefore(minKeepDate)) {
                dailyMut[dayKey] = bucket.toMutableNestedMap()
            }
        }

        val hourlyMut = LinkedHashMap<String, MutableMap<String, MutableMap<String, OpCounter>>>()
        state.hourly.forEach { (hourKey, bucket) ->
            val parsed = runCatching { LocalDateTime.parse(hourKey, HOUR_KEY_FORMATTER) }.getOrNull()
            if (parsed != null && !parsed.isBefore(minKeepHour)) {
                hourlyMut[hourKey] = bucket.toMutableNestedMap()
            }
        }

        var maxTs = state.lastIngestedTs
        var changed = (dailyMut.size != state.daily.size) || (hourlyMut.size != state.hourly.size)

        events.sortedBy { it.ts }.forEach { ev ->
            if (ev.ts <= 0L || ev.pkg.isBlank() || ev.op.isBlank()) return@forEach
            val zdt = Instant.ofEpochMilli(ev.ts).atZone(zoneId)
            val eventDate = zdt.toLocalDate()
            if (eventDate.isBefore(minKeepDate)) return@forEach

            val key = eventFingerprint(ev)
            if (key in seenSet) return@forEach
            if (ev.ts < state.lastIngestedTs && state.seenKeys.size >= MAX_SEEN_KEYS) return@forEach

            seenSet.add(key)
            if (ev.ts > maxTs) maxTs = ev.ts
            changed = true

            val weight = ev.count.coerceAtLeast(1)
            val delta = OpCounter(
                total = weight,
                bg = if (ev.isBackground) weight else 0,
                blocked = if (ev.isBlocked) weight else 0,
                bgBlocked = if (ev.isBlocked && ev.isBackground) weight else 0
            )

            val dayKey = eventDate.toString()
            addCounter(dailyMut, dayKey, ev.pkg, ev.op, delta)

            val eventHour = zdt.toLocalDateTime().truncatedTo(ChronoUnit.HOURS)
            if (!eventHour.isBefore(minKeepHour)) {
                val hourKey = eventHour.format(HOUR_KEY_FORMATTER)
                addCounter(hourlyMut, hourKey, ev.pkg, ev.op, delta)
            }
        }

        if (!changed) return state

        val trimmedSeen = if (seenSet.size > MAX_SEEN_KEYS) {
            seenSet.toList().takeLast(MAX_SEEN_KEYS)
        } else {
            seenSet.toList()
        }

        return StatsV2State(
            lastIngestedTs = maxTs,
            seenKeys = trimmedSeen,
            daily = dailyMut.mapValues { (_, apps) -> BucketCounters(apps.mapValues { it.value.toMap() }) },
            hourly = hourlyMut.mapValues { (_, apps) -> BucketCounters(apps.mapValues { it.value.toMap() }) }
        )
    }

    internal fun computeGlobalAnalytics(
        state: StatsV2State,
        range: StatsRange,
        recentEvents: List<PermEvent> = emptyList(),
        nowDateTime: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): GlobalAnalyticsSnapshot {
        val bucketsWithKeys = selectRangeBuckets(state, range, nowDateTime)
        val trend = ArrayList<TrendBucket>(bucketsWithKeys.size)
        val appTotals = HashMap<String, OpCounter>()
        val appOpTotals = HashMap<String, HashMap<String, OpCounter>>()
        val globalOpTotals = HashMap<String, OpCounter>()

        var total = 0
        var bgTotal = 0
        var blockedTotal = 0

        for ((label, bucket) in bucketsWithKeys) {
            var bucketTotal = 0
            var bucketBg = 0
            var bucketBlocked = 0

            bucket?.apps?.forEach { (pkg, ops) ->
                val perAppOps = appOpTotals.getOrPut(pkg) { HashMap() }
                ops.forEach { (op, c) ->
                    bucketTotal += c.total
                    bucketBg += c.bg
                    bucketBlocked += c.blocked

                    appTotals[pkg] = (appTotals[pkg] ?: OpCounter()).plus(c)
                    perAppOps[op] = (perAppOps[op] ?: OpCounter()).plus(c)
                    globalOpTotals[op] = (globalOpTotals[op] ?: OpCounter()).plus(c)
                }
            }

            total += bucketTotal
            bgTotal += bucketBg
            blockedTotal += bucketBlocked
            trend += TrendBucket(
                label = label,
                fgCount = (bucketTotal - bucketBg).coerceAtLeast(0),
                bgCount = bucketBg,
                blockedCount = bucketBlocked
            )
        }

        val findings = detectAttentionFindings(
            state = state,
            rangeAppOpTotals = appOpTotals,
            recentEvents = recentEvents,
            filterPkg = null,
            nowDateTime = nowDateTime,
            zoneId = zoneId
        )
        val findingsByPkg = findings.groupingBy { it.pkg }.eachCount()

        val allRanked = appTotals.entries
            .filter { it.value.total > 0 }
            .map { (pkg, c) ->
                AppRankItem(
                    pkg = pkg,
                    total = c.total,
                    bgCount = c.bg,
                    blockedCount = c.blocked,
                    attentionCount = findingsByPkg[pkg] ?: 0,
                    isRoutineSystem = isRoutineSystemPackage(pkg)
                )
            }
            .sortedWith(
                compareByDescending<AppRankItem> { it.total }
                    .thenByDescending { it.blockedCount }
                    .thenBy { it.pkg }
            )

        val topUserApps = allRanked.filterNot { it.isRoutineSystem }.take(20)
        val routineSystemApps = allRanked.filter { it.isRoutineSystem }.take(20)
        val fgTotal = (total - bgTotal).coerceAtLeast(0)
        val avgDivisor = avgDivisorForRange(range, nowDateTime)
        val peak = trend.maxOfOrNull { it.total } ?: 0

        return GlobalAnalyticsSnapshot(
            range = range,
            total = total,
            fgTotal = fgTotal,
            bgTotal = bgTotal,
            blockedTotal = blockedTotal,
            avgPerBucket = total.toFloat() / avgDivisor,
            peakBucket = peak,
            trend = trend,
            attentionFindings = findings,
            topUserApps = topUserApps,
            routineSystemApps = routineSystemApps,
            categoryBreakdown = buildCategoryBreakdown(globalOpTotals)
        )
    }

    internal fun computeAppAnalytics(
        state: StatsV2State,
        pkg: String,
        range: StatsRange,
        recentEvents: List<PermEvent> = emptyList(),
        nowDateTime: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): AppAnalyticsSnapshot {
        val bucketsWithKeys = selectRangeBuckets(state, range, nowDateTime)
        val trend = ArrayList<TrendBucket>(bucketsWithKeys.size)
        val opTotals = HashMap<String, OpCounter>()

        var total = 0
        var bgTotal = 0
        var blockedTotal = 0
        var bgBlockedTotal = 0

        for ((label, bucket) in bucketsWithKeys) {
            var bucketTotal = 0
            var bucketBg = 0
            var bucketBlocked = 0

            bucket?.apps?.get(pkg)?.forEach { (op, c) ->
                bucketTotal += c.total
                bucketBg += c.bg
                bucketBlocked += c.blocked
                bgBlockedTotal += c.bgBlocked
                opTotals[op] = (opTotals[op] ?: OpCounter()).plus(c)
            }

            total += bucketTotal
            bgTotal += bucketBg
            blockedTotal += bucketBlocked
            trend += TrendBucket(
                label = label,
                fgCount = (bucketTotal - bucketBg).coerceAtLeast(0),
                bgCount = bucketBg,
                blockedCount = bucketBlocked
            )
        }

        val appOpMap = if (opTotals.isEmpty()) emptyMap() else mapOf(pkg to opTotals)
        val findings = detectAttentionFindings(
            state = state,
            rangeAppOpTotals = appOpMap,
            recentEvents = recentEvents,
            filterPkg = pkg,
            nowDateTime = nowDateTime,
            zoneId = zoneId
        )

        val fgTotal = (total - bgTotal).coerceAtLeast(0)
        val avgDivisor = avgDivisorForRange(range, nowDateTime)
        val peak = trend.maxOfOrNull { it.total } ?: 0

        return AppAnalyticsSnapshot(
            pkg = pkg,
            range = range,
            total = total,
            fgTotal = fgTotal,
            bgTotal = bgTotal,
            blockedTotal = blockedTotal,
            bgBlockedTotal = bgBlockedTotal,
            avgPerBucket = total.toFloat() / avgDivisor,
            peakBucket = peak,
            trend = trend,
            attentionFindings = findings,
            categoryBreakdown = buildCategoryBreakdown(opTotals)
        )
    }

    internal fun detectAttentionFindings(
        state: StatsV2State,
        rangeAppOpTotals: Map<String, Map<String, OpCounter>>,
        recentEvents: List<PermEvent>,
        filterPkg: String?,
        nowDateTime: LocalDateTime = LocalDateTime.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): List<AttentionFinding> {
        val nowMs = nowDateTime.atZone(zoneId).toInstant().toEpochMilli()
        val windowStartMs = nowMs - SLIDING_WINDOW_MS

        // 1. Sliding 60-min counters from raw recentEvents
        val recent60m = HashMap<Pair<String, String>, OpCounter>()
        recentEvents.forEach { ev ->
            if (ev.pkg.isBlank() || ev.op.isBlank()) return@forEach
            if (filterPkg != null && ev.pkg != filterPkg) return@forEach
            if (ev.ts !in windowStartMs..nowMs) return@forEach
            val w = ev.count.coerceAtLeast(1)
            val key = ev.pkg to ev.op
            val delta = OpCounter(
                total = w,
                bg = if (ev.isBackground) w else 0,
                blocked = if (ev.isBlocked) w else 0,
                bgBlocked = if (ev.isBlocked && ev.isBackground) w else 0
            )
            recent60m[key] = (recent60m[key] ?: OpCounter()).plus(delta)
        }

        // 2. Latest current-hour persisted bucket (covers cases where recentEvents is empty/truncated)
        val currentHourKey = nowDateTime.truncatedTo(ChronoUnit.HOURS).format(HOUR_KEY_FORMATTER)
        val prevHourKey = nowDateTime.truncatedTo(ChronoUnit.HOURS).minusHours(1).format(HOUR_KEY_FORMATTER)
        val hourPairs = HashMap<Pair<String, String>, OpCounter>()
        state.hourly[currentHourKey]?.apps?.forEach { (pkg, ops) ->
            if (filterPkg != null && pkg != filterPkg) return@forEach
            ops.forEach { (op, c) ->
                hourPairs[pkg to op] = c
            }
        }
        // If current hour has < 20 minutes elapsed and recentEvents wasn't supplied, also peek prevHour safely
        if (recentEvents.isEmpty() && nowDateTime.minute < 20) {
            state.hourly[prevHourKey]?.apps?.forEach { (pkg, ops) ->
                if (filterPkg != null && pkg != filterPkg) return@forEach
                ops.forEach { (op, c) ->
                    val k = pkg to op
                    hourPairs[k] = (hourPairs[k] ?: OpCounter()).plus(c)
                }
            }
        }

        val combined60mKeys = recent60m.keys + hourPairs.keys
        val findings = ArrayList<AttentionFinding>()
        val coveredDenied = HashSet<Pair<String, String>>()

        for (pair in combined60mKeys) {
            val (pkg, op) = pair
            if (filterPkg == null && isRoutineSystemPackage(pkg)) continue
            val r = recent60m[pair]
            val h = hourPairs[pair]
            val total60m = maxOf(r?.total ?: 0, h?.total ?: 0)
            val blocked60m = maxOf(r?.blocked ?: 0, h?.blocked ?: 0)
            val threshold = attentionThresholdForOp(op)
            val opLabel = displayOpLabel(op)

            if (blocked60m >= threshold) {
                coveredDenied.add(pair)
                findings += AttentionFinding(
                    pkg = pkg,
                    op = op,
                    kind = AttentionKind.FREQUENT_DENIED,
                    count = blocked60m,
                    message = "1 小时内「$opLabel」被拦截后仍反复尝试 $blocked60m 次"
                )
            } else if (total60m >= threshold && pair !in coveredDenied) {
                findings += AttentionFinding(
                    pkg = pkg,
                    op = op,
                    kind = AttentionKind.FREQUENT_ACCESS,
                    count = total60m,
                    message = "1 小时内反复触发「$opLabel」$total60m 次"
                )
            }
        }

        // 3. Background access findings for non-routine apps with bgCount > 0 in selected range
        rangeAppOpTotals.forEach { (pkg, ops) ->
            if (filterPkg != null && pkg != filterPkg) return@forEach
            if (isRoutineSystemPackage(pkg)) return@forEach
            val bgTotalForApp = ops.values.sumOf { it.bg }
            if (bgTotalForApp <= 0) return@forEach
            val topBgEntry = ops.entries
                .filter { it.value.bg > 0 }
                .maxByOrNull { it.value.bg }
                ?: return@forEach
            val topOp = topBgEntry.key
            val topOpLabel = displayOpLabel(topOp)
            val bgOpKinds = ops.values.count { it.bg > 0 }
            val msg = if (bgOpKinds > 1) {
                "后台触发「$topOpLabel」等 $bgOpKinds 项权限共 $bgTotalForApp 次"
            } else {
                "后台触发「$topOpLabel」$bgTotalForApp 次"
            }
            findings += AttentionFinding(
                pkg = pkg,
                op = topOp,
                kind = AttentionKind.BACKGROUND_ACCESS,
                count = bgTotalForApp,
                message = msg
            )
        }

        return findings.sortedWith(
            compareBy<AttentionFinding> { kindPriority(it.kind) }
                .thenByDescending { it.count }
                .thenBy { it.pkg }
        )
    }

    private fun kindPriority(kind: AttentionKind): Int = when (kind) {
        AttentionKind.FREQUENT_DENIED -> 0
        AttentionKind.FREQUENT_ACCESS -> 1
        AttentionKind.BACKGROUND_ACCESS -> 2
    }

    private fun selectRangeBuckets(
        state: StatsV2State,
        range: StatsRange,
        nowDateTime: LocalDateTime
    ): List<Pair<String, BucketCounters?>> {
        return when (range) {
            StatsRange.TODAY_24H -> {
                val today = nowDateTime.toLocalDate()
                (0..23).map { hour ->
                    val dt = today.atTime(hour, 0)
                    val key = dt.format(HOUR_KEY_FORMATTER)
                    val label = String.format(java.util.Locale.US, "%02d", hour)
                    label to state.hourly[key]
                }
            }
            StatsRange.DAYS_7, StatsRange.DAYS_30 -> {
                val today = nowDateTime.toLocalDate()
                val days = range.days
                ((days - 1) downTo 0).map { offset ->
                    val d = today.minusDays(offset.toLong())
                    val key = d.toString()
                    val label = "${d.monthValue}/${d.dayOfMonth}"
                    label to state.daily[key]
                }
            }
        }
    }

    private fun avgDivisorForRange(range: StatsRange, nowDateTime: LocalDateTime): Float = when (range) {
        StatsRange.TODAY_24H -> (nowDateTime.hour + 1).coerceAtLeast(1).toFloat()
        StatsRange.DAYS_7 -> 7f
        StatsRange.DAYS_30 -> 30f
    }

    private fun buildCategoryBreakdown(opTotals: Map<String, OpCounter>): List<CategoryBreakdownItem> {
        if (opTotals.isEmpty()) return emptyList()
        val grouped = LinkedHashMap<PermCategory, MutableList<OpCountItem>>()
        opTotals.forEach { (op, c) ->
            if (c.total <= 0) return@forEach
            val cat = categoryForOp(op)
            grouped.getOrPut(cat) { ArrayList() } += OpCountItem(
                op = op,
                label = displayOpLabel(op),
                total = c.total,
                bgCount = c.bg,
                blockedCount = c.blocked
            )
        }

        return grouped.map { (cat, items) ->
            val sortedOps = items.sortedWith(
                compareByDescending<OpCountItem> { it.total }
                    .thenByDescending { it.blockedCount }
                    .thenBy { it.op }
            )
            CategoryBreakdownItem(
                category = cat,
                total = sortedOps.sumOf { it.total },
                bgCount = sortedOps.sumOf { it.bgCount },
                blockedCount = sortedOps.sumOf { it.blockedCount },
                ops = sortedOps
            )
        }.sortedWith(
            compareByDescending<CategoryBreakdownItem> { it.total }
                .thenByDescending { it.blockedCount }
                .thenBy { it.category.ordinal }
        )
    }

    private fun categoryForOp(op: String): PermCategory {
        val norm = PermCatalog.normalizeOpName(op)
        if (norm == "ANDROID_ID" || norm == "TRACKER_BLOCK") return PermCategory.PRIVACY
        return PermCatalog.BY_OP[norm]?.category ?: PermCategory.BEHAVIOR
    }

    private fun displayOpLabel(op: String): String {
        return PermCatalog.labelForOp(op)
    }

    private fun computePeriodStatsFromV2(
        state: StatsV2State,
        days: Int,
        nowDate: LocalDate = LocalDate.now()
    ): PeriodStats {
        val safeDays = days.coerceIn(1, RETENTION_DAYS)
        val series = ArrayList<DailyActivity>(safeDays)
        var total = 0
        var blocked = 0
        var bgBlocked = 0
        val appTotals = HashMap<String, Int>()
        val opTotals = HashMap<String, Int>()

        for (offset in (safeDays - 1) downTo 0) {
            val dayKey = nowDate.minusDays(offset.toLong()).toString()
            val bucket = state.daily[dayKey]
            var dTotal = 0
            var dBlocked = 0
            var dBgBlocked = 0
            val dApps = HashMap<String, Int>()
            val dOps = HashMap<String, Int>()

            bucket?.apps?.forEach { (pkg, ops) ->
                ops.forEach { (op, c) ->
                    dTotal += c.total
                    dBlocked += c.blocked
                    dBgBlocked += c.bgBlocked
                    dApps[pkg] = (dApps[pkg] ?: 0) + c.total
                    dOps[op] = (dOps[op] ?: 0) + c.total
                    appTotals[pkg] = (appTotals[pkg] ?: 0) + c.total
                    opTotals[op] = (opTotals[op] ?: 0) + c.total
                }
            }

            series += DailyActivity(
                dayKey = dayKey,
                total = dTotal,
                blocked = dBlocked,
                bgBlocked = dBgBlocked,
                appCounts = dApps,
                opCounts = dOps
            )
            total += dTotal
            blocked += dBlocked
            bgBlocked += dBgBlocked
        }

        val topApps = appTotals.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(10)
            .map { it.key to it.value }

        val topOps = opTotals.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(10)
            .map { it.key to it.value }

        return PeriodStats(
            days = safeDays,
            total = total,
            blocked = blocked,
            bgBlocked = bgBlocked,
            dailySeries = series,
            topApps = topApps,
            topOps = topOps
        )
    }

    // ------------------------------------------------------------------------
    // Legacy V1 Pure Helpers (kept for backwards compatibility with unit tests)
    // ------------------------------------------------------------------------

    internal fun ingestIntoState(
        state: StatsState,
        events: List<PermEvent>,
        nowDate: LocalDate = LocalDate.now(),
        zoneId: ZoneId = ZoneId.systemDefault()
    ): StatsState {
        val minKeepDate = nowDate.minusDays((RETENTION_DAYS - 1).toLong())
        val seenSet = LinkedHashSet(state.seenKeys)
        val dailyMut = LinkedHashMap<String, DailyActivity>()
        state.daily.forEach { (key, activity) ->
            val parsedDate = runCatching { LocalDate.parse(key) }.getOrNull()
            if (parsedDate != null && !parsedDate.isBefore(minKeepDate)) {
                dailyMut[key] = activity
            }
        }

        var maxTs = state.lastIngestedTs
        var changed = dailyMut.size != state.daily.size

        events.sortedBy { it.ts }.forEach { ev ->
            if (ev.ts <= 0L || ev.pkg.isBlank() || ev.op.isBlank()) return@forEach
            val eventDate = Instant.ofEpochMilli(ev.ts).atZone(zoneId).toLocalDate()
            if (eventDate.isBefore(minKeepDate)) return@forEach

            val key = eventFingerprint(ev)
            if (key in seenSet) return@forEach
            if (ev.ts < state.lastIngestedTs && state.seenKeys.size >= MAX_SEEN_KEYS) return@forEach

            seenSet.add(key)
            if (ev.ts > maxTs) maxTs = ev.ts
            changed = true

            val dayKey = eventDate.toString()
            val prev = dailyMut[dayKey] ?: DailyActivity(dayKey = dayKey)
            val weight = ev.count.coerceAtLeast(1)
            val blockedAdd = if (ev.isBlocked) weight else 0
            val bgBlockedAdd = if (ev.isBlocked && ev.isBackground) weight else 0

            val nextApps = LinkedHashMap(prev.appCounts)
            nextApps[ev.pkg] = (nextApps[ev.pkg] ?: 0) + weight

            val nextOps = LinkedHashMap(prev.opCounts)
            nextOps[ev.op] = (nextOps[ev.op] ?: 0) + weight

            dailyMut[dayKey] = prev.copy(
                total = prev.total + weight,
                blocked = prev.blocked + blockedAdd,
                bgBlocked = prev.bgBlocked + bgBlockedAdd,
                appCounts = nextApps,
                opCounts = nextOps
            )
        }

        if (!changed) return state

        val trimmedSeen = if (seenSet.size > MAX_SEEN_KEYS) {
            seenSet.toList().takeLast(MAX_SEEN_KEYS)
        } else {
            seenSet.toList()
        }

        return StatsState(
            lastIngestedTs = maxTs,
            seenKeys = trimmedSeen,
            daily = dailyMut
        )
    }

    internal fun computePeriodStats(
        state: StatsState,
        days: Int = 7,
        nowDate: LocalDate = LocalDate.now()
    ): PeriodStats {
        val safeDays = days.coerceIn(1, RETENTION_DAYS)
        val series = ArrayList<DailyActivity>(safeDays)
        var total = 0
        var blocked = 0
        var bgBlocked = 0
        val appTotals = HashMap<String, Int>()
        val opTotals = HashMap<String, Int>()

        for (offset in (safeDays - 1) downTo 0) {
            val dayKey = nowDate.minusDays(offset.toLong()).toString()
            val day = state.daily[dayKey] ?: DailyActivity(dayKey = dayKey)
            series += day
            total += day.total
            blocked += day.blocked
            bgBlocked += day.bgBlocked
            day.appCounts.forEach { (pkg, c) ->
                appTotals[pkg] = (appTotals[pkg] ?: 0) + c
            }
            day.opCounts.forEach { (op, c) ->
                opTotals[op] = (opTotals[op] ?: 0) + c
            }
        }

        val topApps = appTotals.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(10)
            .map { it.key to it.value }

        val topOps = opTotals.entries
            .sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(10)
            .map { it.key to it.value }

        return PeriodStats(
            days = safeDays,
            total = total,
            blocked = blocked,
            bgBlocked = bgBlocked,
            dailySeries = series,
            topApps = topApps,
            topOps = topOps
        )
    }

    // ------------------------------------------------------------------------
    // Internal Persistence & Map Utilities
    // ------------------------------------------------------------------------

    private fun BucketCounters.toMutableNestedMap(): MutableMap<String, MutableMap<String, OpCounter>> {
        val out = LinkedHashMap<String, MutableMap<String, OpCounter>>(apps.size)
        apps.forEach { (pkg, ops) ->
            out[pkg] = LinkedHashMap(ops)
        }
        return out
    }

    private fun addCounter(
        target: MutableMap<String, MutableMap<String, MutableMap<String, OpCounter>>>,
        bucketKey: String,
        pkg: String,
        op: String,
        delta: OpCounter
    ) {
        val pkgMap = target.getOrPut(bucketKey) { LinkedHashMap() }
        val opMap = pkgMap.getOrPut(pkg) { LinkedHashMap() }
        opMap[op] = (opMap[op] ?: OpCounter()).plus(delta)
    }

    private fun eventFingerprint(ev: PermEvent): String =
        "${ev.ts}|${ev.pkg}|${ev.op}|${ev.action}|${if (ev.isBackground) 1 else 0}|${ev.count}"

    private fun loadV2State(context: Context): StatsV2State {
        val file = File(context.applicationContext.filesDir, FILE_NAME_V2)
        if (!file.exists()) return StatsV2State()
        return runCatching {
            json.decodeFromString(StatsV2State.serializer(), file.readText(Charsets.UTF_8))
        }.getOrDefault(StatsV2State())
    }

    private fun saveV2State(context: Context, state: StatsV2State) {
        runCatching {
            val encoded = json.encodeToString(StatsV2State.serializer(), state)
            val file = File(context.applicationContext.filesDir, FILE_NAME_V2)
            val tmp = File(context.applicationContext.filesDir, "$FILE_NAME_V2.tmp")
            tmp.writeText(encoded, Charsets.UTF_8)
            if (!tmp.renameTo(file)) {
                file.writeText(encoded, Charsets.UTF_8)
                tmp.delete()
            }
        }
    }
}
