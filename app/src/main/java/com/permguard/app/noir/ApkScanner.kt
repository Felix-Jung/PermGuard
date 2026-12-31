package com.permguard.app.noir

import android.content.Context
import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.content.ContextCompat
import com.permguard.app.root.ActiveBackend
import com.permguard.app.root.PrivilegedShell
import com.permguard.app.root.RootShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.InputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipFile

class AppListPermissionMissingException : IllegalStateException("未获取“读取应用列表”权限")

data class ScanProgress(
    val current: Int,
    val total: Int,
    val currentPackage: String
)

/**
 * On-device NOIR static scanner:
 * 1. Enumerates installed packages via PackageManager (with Root/Shizuku fallback on restricted ROMs).
 * 2. Keeps candidates holding INTERNET + at least one NOIR SENSITIVE permission.
 * 3. Streams classes*.dex (prioritized), resources.arsc, primary-ABI .so, and assets/res/raw in
 *    bounded 256KB sliding windows (zero whole-file OOM) while filtering noise before capping URLs.
 * 4. Runs NOIR's Domains / Rules / Classifier / Advisor pipeline locally.
 */
object ApkScanner {

    const val RULES_VERSION = 2
    private const val URL_LIMIT = 400
    private const val STREAM_CHUNK_BYTES = 256 * 1024
    private const val STREAM_OVERLAP_BYTES = 512
    const val PERMISSION_GET_INSTALLED_APPS = "com.android.permission.GET_INSTALLED_APPS"
    private val SCHEMES = listOf("https://", "http://", "wss://", "ws://", "coaps://", "coap://")

    fun romRequiresInstalledAppsPermission(context: Context): Boolean {
        return try {
            context.packageManager.getPermissionInfo(PERMISSION_GET_INSTALLED_APPS, 0)
            true
        } catch (_: Throwable) {
            false
        }
    }

    fun hasAppListAccess(context: Context): Boolean {
        val pm = context.packageManager
        if (romRequiresInstalledAppsPermission(context)) {
            if (ContextCompat.checkSelfPermission(context, PERMISSION_GET_INSTALLED_APPS) != PackageManager.PERMISSION_GRANTED) {
                return false
            }
        }
        return getInstalledPackages(pm).size > 5
    }

    suspend fun tryGrantAppListViaRoot(pkg: String): Boolean {
        val safePkg = pkg.replace(Regex("[^a-zA-Z0-9._-]"), "")
        val res = PrivilegedShell.exec(
            """
            pm grant $safePkg $PERMISSION_GET_INSTALLED_APPS 2>/dev/null || true
            cmd appops set --user 0 $safePkg 10022 allow 2>/dev/null || true
            cmd appops set --user 0 $safePkg GET_INSTALLED_APPS allow 2>/dev/null || true
            """.trimIndent(),
            timeoutSec = 8
        )
        return res.isSuccess
    }

    suspend fun scanDevice(
        context: Context,
        previous: List<AppAuditResult> = emptyList(),
        onProgress: (ScanProgress) -> Unit = {},
        onPartialSummary: (ScanSummary) -> Unit = {}
    ): ScanSummary = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        var packages = getInstalledPackages(pm)

        if (packages.size <= 5 && PrivilegedShell.resolveActiveBackend() != ActiveBackend.NONE) {
            tryGrantAppListViaRoot(context.packageName)
            packages = getInstalledPackages(pm)
            if (packages.size <= 5) {
                packages = enumeratePackagesViaPrivilegedShell(pm)
            }
        }

        if (packages.size <= 5) {
            throw AppListPermissionMissingException()
        }

        val totalPackages = packages.size

        val candidates = packages.filter { pkgInfo ->
            if (pkgInfo.packageName == context.packageName) return@filter false
            val perms = pkgInfo.requestedPermissions ?: return@filter false
            var hasInternet = false
            var hasSensitive = false
            for (p in perms) {
                val shortName = p.substringAfterLast('.')
                if (shortName == "INTERNET") hasInternet = true
                if (shortName in Rules.SENSITIVE) hasSensitive = true
                if (hasInternet && hasSensitive) break
            }
            hasInternet && hasSensitive
        }

        val results = ArrayList<AppAuditResult>(candidates.size)
        val uniqueTrackers = LinkedHashSet<String>()
        var highRiskRunning = 0
        var lastEmitMs = 0L

        onPartialSummary(
            ScanSummary(
                scannedAtMillis = System.currentTimeMillis(),
                totalPackagesOnDevice = totalPackages,
                candidatePackages = 0,
                highRiskCount = 0,
                uniqueTrackerDomains = emptyList(),
                apps = emptyList()
            )
        )

        val previousByPkg = previous.associateBy { it.pkg }
        var reusedCount = 0

        fun emitPartial(idx: Int) {
            val nowMs = SystemClock.elapsedRealtime()
            if (idx == 0 || idx == candidates.lastIndex || nowMs - lastEmitMs >= 200L) {
                lastEmitMs = nowMs
                val snapshotSorted = results.sortedWith(
                    compareByDescending<AppAuditResult> { it.score }
                        .thenByDescending { it.trackerHosts.size }
                        .thenBy { it.pkg }
                )
                onPartialSummary(
                    ScanSummary(
                        scannedAtMillis = System.currentTimeMillis(),
                        totalPackagesOnDevice = totalPackages,
                        candidatePackages = results.size,
                        highRiskCount = highRiskRunning,
                        uniqueTrackerDomains = uniqueTrackers.sorted(),
                        apps = snapshotSorted,
                        reusedCount = reusedCount
                    )
                )
            }
        }

        candidates.forEachIndexed { idx, pkgInfo ->
            currentCoroutineContext().ensureActive()
            val pkg = pkgInfo.packageName
            val appInfo = pkgInfo.applicationInfo
            val appName = appInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
            onProgress(ScanProgress(idx + 1, candidates.size, appName))

            // Incremental scan: reuse previous result only when package AND scanner ruleset are unchanged
            val prev = previousByPkg[pkg]
            if (prev != null &&
                prev.rulesVersion == RULES_VERSION &&
                prev.lastUpdateTime > 0L &&
                prev.lastUpdateTime == pkgInfo.lastUpdateTime &&
                prev.versionCode == versionCodeOf(pkgInfo)
            ) {
                results += prev.copy(appName = appName)
                uniqueTrackers.addAll(prev.trackerHosts)
                if (prev.score >= RiskThresholds.HIGH_RISK_SCORE) highRiskRunning++
                reusedCount++
                emitPartial(idx)
                return@forEachIndexed
            }

            val entry = auditPackage(pm, pkgInfo, appName)
            results += entry
            uniqueTrackers.addAll(entry.trackerHosts)
            if (entry.score >= RiskThresholds.HIGH_RISK_SCORE) highRiskRunning++

            emitPartial(idx)
        }

        val sorted = results.sortedWith(
            compareByDescending<AppAuditResult> { it.score }
                .thenByDescending { it.trackerHosts.size }
                .thenBy { it.pkg }
        )

        ScanSummary(
            scannedAtMillis = System.currentTimeMillis(),
            totalPackagesOnDevice = totalPackages,
            candidatePackages = candidates.size,
            highRiskCount = sorted.count { it.score >= RiskThresholds.HIGH_RISK_SCORE },
            uniqueTrackerDomains = uniqueTrackers.sorted(),
            apps = sorted,
            reusedCount = reusedCount
        )
    }

    /**
     * Runs the full NOIR static privacy audit pipeline on a single installed package.
     */
    suspend fun scanSingleApp(context: Context, pkg: String): AppAuditResult? = withContext(Dispatchers.IO) {
        val pm = context.packageManager
        val pkgInfo = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
            }
        }.getOrNull() ?: return@withContext null

        val appName = pkgInfo.applicationInfo?.loadLabel(pm)?.toString()?.takeIf { it.isNotBlank() } ?: pkg
        auditPackage(pm, pkgInfo, appName)
    }

    private suspend fun auditPackage(
        @Suppress("UNUSED_PARAMETER") pm: PackageManager,
        pkgInfo: PackageInfo,
        appName: String
    ): AppAuditResult {
        val pkg = pkgInfo.packageName
        val appInfo = pkgInfo.applicationInfo
        val allPerms = pkgInfo.requestedPermissions.orEmpty().map { it.substringAfterLast('.') }
        val sensitivePerms = allPerms.filter { it in Rules.SENSITIVE }.distinct()
        val grantedPerms = extractGrantedSensitive(pkgInfo)
        val isSystem = appInfo != null &&
            ((appInfo.flags and ApplicationInfo.FLAG_SYSTEM) != 0 ||
                (appInfo.flags and ApplicationInfo.FLAG_UPDATED_SYSTEM_APP) != 0)
        val debuggable = appInfo != null && (appInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE) != 0

        val apkPaths = collectApkPaths(appInfo)
        val dexScan = scanApksForEndpointsAndSdks(apkPaths)
        val sanitizedUrls = Urls.sanitize(dexScan.urls)

        val uploadHosts = sanitizedUrls.filter { url ->
            Rules.isUpload(url) || Exposure.hostOf(url)?.let { host ->
                !Domains.isIgnored(host) && !Domains.isTestHost(host) &&
                    Domains.classify(host) == DomainClass.TRACKER
            } == true
        }.mapNotNull { Exposure.hostOf(it) }.toHashSet()

        val trackerHosts = ArrayList<String>()
        val reviewHosts = ArrayList<String>()
        val functionalHosts = ArrayList<String>()

        val allHosts = sanitizedUrls.mapNotNull { Exposure.hostOf(it) }.distinct().sorted()
        for (host in allHosts) {
            if (Domains.isIgnored(host) || Domains.isTestHost(host)) continue
            when (Domains.classify(host)) {
                DomainClass.TRACKER -> trackerHosts.add(host)
                DomainClass.REVIEW -> if (host in uploadHosts) reviewHosts.add(host)
                DomainClass.FUNCTIONAL -> if (host in uploadHosts) functionalHosts.add(host)
            }
        }

        val commandEndpoints = sanitizedUrls.filter { Rules.isCommand(it) }
        val trackerSdks = (Trackers.fromEndpoints(sanitizedUrls) + dexScan.sdks).toSortedSet().toList()
        val dataTypes = Exposure.dataTypes(sensitivePerms)
        val vendor = Classifier.vendor(pkg)
        val category = Classifier.category(pkg, sanitizedUrls, isSystem)
        val breakdown = Rules.breakdown(sensitivePerms, sanitizedUrls, isSystem, debuggable)
        val score = breakdown.values.sum()
        val recommendations = Advisor.advise(
            pkg = pkg,
            isSystem = isSystem,
            category = category,
            permissions = sensitivePerms,
            dataTypes = dataTypes,
            trackerHosts = trackerHosts,
            commandEndpoints = commandEndpoints,
            allEndpoints = sanitizedUrls
        )

        return AppAuditResult(
            pkg = pkg,
            appName = appName,
            uid = appInfo?.uid ?: -1,
            isSystem = isSystem,
            debuggable = debuggable,
            versionName = pkgInfo.versionName ?: "",
            versionCode = versionCodeOf(pkgInfo),
            sharedUid = pkgInfo.sharedUserId,
            permissions = sensitivePerms,
            grantedPermissions = grantedPerms,
            dataTypes = dataTypes,
            trackerHosts = trackerHosts.distinct().sorted(),
            reviewHosts = reviewHosts.distinct().sorted(),
            functionalHosts = functionalHosts.distinct().sorted(),
            commandEndpoints = commandEndpoints.take(20),
            trackerSdks = trackerSdks,
            category = category,
            vendor = vendor,
            score = score,
            scoreReasons = breakdown,
            recommendations = recommendations,
            endpointsTruncated = dexScan.truncated,
            lastUpdateTime = pkgInfo.lastUpdateTime,
            rulesVersion = RULES_VERSION
        )
    }

    private fun versionCodeOf(pkgInfo: PackageInfo): Long {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pkgInfo.longVersionCode
        } else {
            @Suppress("DEPRECATION")
            pkgInfo.versionCode.toLong()
        }
    }

    private fun getInstalledPackages(pm: PackageManager): List<PackageInfo> {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getInstalledPackages(PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
            } else {
                @Suppress("DEPRECATION")
                pm.getInstalledPackages(PackageManager.GET_PERMISSIONS)
            }
        } catch (_: Throwable) {
            emptyList()
        }
    }

    private suspend fun enumeratePackagesViaPrivilegedShell(pm: PackageManager): List<PackageInfo> {
        val res = RootShell.exec("pm list packages -f", timeoutSec = 15)
        if (!res.isSuccess || res.stdout.isBlank()) return emptyList()
        val out = ArrayList<PackageInfo>()
        res.stdout.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (!trimmed.startsWith("package:")) return@forEach
            val eqIdx = trimmed.lastIndexOf('=')
            if (eqIdx <= 8) return@forEach
            val apkPath = trimmed.substring(8, eqIdx)
            val pkg = trimmed.substring(eqIdx + 1).trim()
            if (pkg.isEmpty()) return@forEach
            val info = try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
                } else {
                    @Suppress("DEPRECATION")
                    pm.getPackageInfo(pkg, PackageManager.GET_PERMISSIONS)
                }
            } catch (_: Throwable) {
                try {
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        pm.getPackageArchiveInfo(apkPath, PackageManager.PackageInfoFlags.of(PackageManager.GET_PERMISSIONS.toLong()))
                    } else {
                        @Suppress("DEPRECATION")
                        pm.getPackageArchiveInfo(apkPath, PackageManager.GET_PERMISSIONS)
                    }
                } catch (_: Throwable) {
                    null
                }
            }
            if (info != null) out += info
        }
        return out
    }

    private fun extractGrantedSensitive(pkgInfo: PackageInfo): List<String> {
        val perms = pkgInfo.requestedPermissions ?: return emptyList()
        val flags = pkgInfo.requestedPermissionsFlags ?: return emptyList()
        val out = ArrayList<String>()
        val count = minOf(perms.size, flags.size)
        for (i in 0 until count) {
            if ((flags[i] and PackageInfo.REQUESTED_PERMISSION_GRANTED) != 0) {
                val shortName = perms[i].substringAfterLast('.')
                if (shortName in Rules.SENSITIVE) {
                    out += shortName
                }
            }
        }
        return out.distinct()
    }

    private fun collectApkPaths(appInfo: ApplicationInfo?): List<String> {
        if (appInfo == null) return emptyList()
        val paths = LinkedHashSet<String>()
        appInfo.publicSourceDir?.let { paths.add(it) }
        appInfo.sourceDir?.let { paths.add(it) }
        appInfo.splitPublicSourceDirs?.forEach { paths.add(it) }
        appInfo.splitSourceDirs?.forEach { paths.add(it) }
        return paths.filter { File(it).canRead() }
    }

    private data class DexScanResult(
        val urls: List<String>,
        val sdks: Set<String>,
        val truncated: Boolean
    )

    private fun entryPriority(name: String, primaryAbiPrefix: String?): Int = when {
        name.endsWith(".dex") -> 0
        name == "resources.arsc" -> 1
        name.startsWith("lib/") && name.endsWith(".so") -> {
            if (primaryAbiPrefix == null || name.startsWith(primaryAbiPrefix)) 2 else -1
        }
        name.startsWith("res/raw/") || name.startsWith("assets/") -> 3
        else -> -1
    }

    private suspend fun scanApksForEndpointsAndSdks(apkPaths: List<String>): DexScanResult {
        val urls = LinkedHashSet<String>()
        val sdks = LinkedHashSet<String>()
        val sdkBytes = Trackers.DEX_SIGNATURES.map { it.first.toByteArray(Charsets.US_ASCII) to it.second }
        val primaryAbi = runCatching { Build.SUPPORTED_ABIS.firstOrNull() }.getOrNull()
        val primaryAbiPrefix = primaryAbi?.let { "lib/$it/" }
        val windowBuf = ByteArray(STREAM_CHUNK_BYTES + STREAM_OVERLAP_BYTES)
        var truncated = false

        for (path in apkPaths) {
            currentCoroutineContext().ensureActive()
            try {
                ZipFile(File(path)).use { zip ->
                    // Prioritize classes*.dex before resources, primary-ABI .so, and assets/res/raw
                    val prioritized = ArrayList<Pair<Int, ZipEntry>>()
                    val entries = zip.entries()
                    while (entries.hasMoreElements()) {
                        val entry = entries.nextElement()
                        if (entry.isDirectory) continue
                        val prio = entryPriority(entry.name, primaryAbiPrefix)
                        if (prio < 0) continue
                        val maxEntrySize = if (prio == 2) 16L * 1024L * 1024L else 40L * 1024L * 1024L
                        if (entry.size > maxEntrySize) continue
                        prioritized.add(prio to entry)
                    }
                    prioritized.sortWith(compareBy<Pair<Int, ZipEntry>> { it.first }.thenBy { it.second.name })

                    for ((prio, entry) in prioritized) {
                        currentCoroutineContext().ensureActive()
                        val isDex = prio == 0
                        if (!isDex && urls.size >= URL_LIMIT) break
                        if (urls.size >= URL_LIMIT && sdks.size >= Trackers.DEX_SIGNATURES.size) break

                        zip.getInputStream(entry).use { stream ->
                            scanStreamWindowed(
                                stream = stream,
                                buffer = windowBuf,
                                isDex = isDex,
                                sdkBytes = sdkBytes,
                                urls = urls,
                                sdks = sdks
                            )
                            if (urls.size >= URL_LIMIT) truncated = true
                        }
                    }
                }
            } catch (_: Throwable) {
                // Unreadable or malformed APK split: skip gracefully
            }
        }
        return DexScanResult(urls.toList(), sdks, truncated)
    }

    private fun scanStreamWindowed(
        stream: InputStream,
        buffer: ByteArray,
        isDex: Boolean,
        sdkBytes: List<Pair<ByteArray, String>>,
        urls: MutableSet<String>,
        sdks: MutableSet<String>
    ) {
        var carry = 0
        while (true) {
            val needUrls = urls.size < URL_LIMIT
            val needSdks = isDex && sdks.size < sdkBytes.size
            if (!needUrls && !needSdks) break

            val read = stream.read(buffer, carry, STREAM_CHUNK_BYTES)
            if (read <= 0) break
            val totalLen = carry + read

            if (needSdks) {
                for ((sig, sdkName) in sdkBytes) {
                    if (sdkName !in sdks && containsBytes(buffer, totalLen, sig)) {
                        sdks.add(sdkName)
                    }
                }
            }
            if (needUrls) {
                extractCleanAsciiUrls(buffer, totalLen, urls, URL_LIMIT)
            }

            carry = minOf(STREAM_OVERLAP_BYTES, totalLen)
            if (carry > 0) {
                System.arraycopy(buffer, totalLen - carry, buffer, 0, carry)
            }
        }
    }

    private fun containsBytes(haystack: ByteArray, length: Int, needle: ByteArray): Boolean {
        if (needle.isEmpty() || length < needle.size) return false
        val first = needle[0]
        val limit = length - needle.size
        var i = 0
        while (i <= limit) {
            if (haystack[i] == first) {
                var matched = true
                for (j in 1 until needle.size) {
                    if (haystack[i + j] != needle[j]) {
                        matched = false
                        break
                    }
                }
                if (matched) return true
            }
            i++
        }
        return false
    }

    private fun extractCleanAsciiUrls(bytes: ByteArray, length: Int, out: MutableSet<String>, limit: Int) {
        var i = 0
        while (i < length - 8 && out.size < limit) {
            val b = bytes[i].toInt() and 0xFF
            // Quick pre-check: URLs only start with 'h', 'w', or 'c'
            if (b == 'h'.code || b == 'w'.code || b == 'c'.code) {
                var matchedScheme = false
                for (scheme in SCHEMES) {
                    if (matchesAscii(bytes, length, i, scheme)) {
                        var end = i + scheme.length
                        while (end < length && end - i < 512) {
                            val c = bytes[end].toInt() and 0xFF
                            if (c <= 0x20 || c >= 0x7F || c == '"'.code || c == '\''.code ||
                                c == '<'.code || c == '>'.code || c == '\\'.code || c == '`'.code
                            ) {
                                break
                            }
                            end++
                        }
                        if (end > i + scheme.length + 3) {
                            val candidate = String(bytes, i, end - i, Charsets.US_ASCII)
                            if (!Urls.isNoise(candidate)) {
                                out.add(candidate)
                            }
                        }
                        i = end
                        matchedScheme = true
                        break
                    }
                }
                if (matchedScheme) continue
            }
            i++
        }
    }

    private fun matchesAscii(bytes: ByteArray, length: Int, offset: Int, pattern: String): Boolean {
        if (offset + pattern.length > length) return false
        for (j in pattern.indices) {
            if ((bytes[offset + j].toInt() and 0xFF) != pattern[j].code) return false
        }
        return true
    }
}
