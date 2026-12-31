package com.permguard.app.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.Settings
import android.util.Log
import android.util.LruCache
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTransformGestures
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
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.permguard.app.data.PlaceInfo
import com.permguard.app.data.PlaceNameResolver
import com.permguard.app.data.PlaceSearchResult
import com.permguard.app.model.GeoCoordConverter
import com.permguard.app.model.GeoPoint
import com.permguard.app.model.MapTileSource
import com.permguard.app.model.PermMode
import com.permguard.app.root.ActiveBackend
import com.permguard.app.root.PrivilegedShell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.util.Collections
import java.util.Locale
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

private const val MIN_MAP_ZOOM = 3
private const val MAX_MAP_ZOOM = 18

private val DUMPSYS_LOCATION_REGEX = Regex(
    """Location\[([a-zA-Z0-9_]+)\s+(-?\d+\.\d+),(-?\d+\.\d+)"""
)

private fun locationProviderPriority(provider: String): Int = when (provider.lowercase(Locale.US)) {
    "gps" -> 0
    "fused" -> 1
    "network" -> 2
    "passive" -> 3
    else -> 4
}

private sealed interface DeviceLocationResult {
    data class Found(val point: GeoPoint) : DeviceLocationResult
    data object NoPermission : DeviceLocationResult
    data object Unavailable : DeviceLocationResult
}

private suspend fun queryCurrentDeviceLocationWgs84(): DeviceLocationResult {
    if (PrivilegedShell.resolveActiveBackend() == ActiveBackend.NONE) {
        return DeviceLocationResult.NoPermission
    }
    val result = PrivilegedShell.exec(
        "dumpsys location | grep -E 'last location=Location\\[' | head -n 12",
        timeoutSec = 5
    )
    if (result.stdout.isBlank()) return DeviceLocationResult.Unavailable
    val candidates = DUMPSYS_LOCATION_REGEX.findAll(result.stdout).mapNotNull { m ->
        val provider = m.groupValues[1]
        val lat = m.groupValues[2].toDoubleOrNull() ?: return@mapNotNull null
        val lng = m.groupValues[3].toDoubleOrNull() ?: return@mapNotNull null
        if (lat !in -85.0511..85.0511 || lng !in -180.0..180.0) return@mapNotNull null
        if (lat == 0.0 && lng == 0.0) return@mapNotNull null
        Triple(locationProviderPriority(provider), lat, lng)
    }.toList()
    val best = candidates.minByOrNull { it.first } ?: return DeviceLocationResult.Unavailable
    return DeviceLocationResult.Found(GeoPoint(best.second, best.third))
}

private data class MapCityJump(
    val name: String,
    val wgsLat: Double,
    val wgsLng: Double,
    val suggestedSource: MapTileSource
)

private val MAP_CITY_JUMPS = listOf(
    MapCityJump("北京", 39.9042, 116.4074, MapTileSource.AMAP),
    MapCityJump("上海", 31.2304, 121.4737, MapTileSource.AMAP),
    MapCityJump("广州", 23.1291, 113.2644, MapTileSource.AMAP),
    MapCityJump("深圳", 22.5431, 114.0579, MapTileSource.AMAP),
    MapCityJump("杭州", 30.2741, 120.1551, MapTileSource.AMAP),
    MapCityJump("成都", 30.5728, 104.0668, MapTileSource.AMAP),
    MapCityJump("东京", 35.6762, 139.6503, MapTileSource.OSM),
    MapCityJump("纽约", 40.7128, -74.0060, MapTileSource.OSM)
)

private object MapTileMemoryCache {
    private val cache = object : LruCache<String, ImageBitmap>(64) {}
    private val inFlight: MutableSet<String> = Collections.synchronizedSet(HashSet())
    private val failed: MutableSet<String> = Collections.synchronizedSet(HashSet())

    fun get(key: String): ImageBitmap? = cache.get(key)

    fun isInFlight(key: String): Boolean = inFlight.contains(key)

    fun isFailed(key: String): Boolean = failed.contains(key)

    fun clearFailed() {
        failed.clear()
    }

    suspend fun fetchTile(key: String, url: String): Boolean {
        if (cache.get(key) != null) return false
        if (!inFlight.add(key)) return false
        return try {
            val bitmap = withContext(Dispatchers.IO) {
                var conn: HttpURLConnection? = null
                try {
                    conn = (URL(url).openConnection() as HttpURLConnection).apply {
                        connectTimeout = 6000
                        readTimeout = 6000
                        requestMethod = "GET"
                        setRequestProperty("User-Agent", "PermGuard/1.0 (Android)")
                        setRequestProperty("Accept", "image/png,image/jpeg,image/*")
                    }
                    if (conn.responseCode in 200..299) {
                        val decoded = conn.inputStream.use { stream ->
                            BitmapFactory.decodeStream(stream)?.asImageBitmap()
                        }
                        if (decoded == null) {
                            Log.w("PermGuardMap", "Tile decode failed $url")
                        }
                        decoded
                    } else {
                        Log.w("PermGuardMap", "Tile HTTP ${conn.responseCode} $url")
                        null
                    }
                } catch (t: Throwable) {
                    Log.w("PermGuardMap", "Tile failed $url: ${t.javaClass.simpleName}: ${t.message}")
                    null
                } finally {
                    conn?.disconnect()
                }
            }
            if (bitmap != null) {
                failed.remove(key)
                cache.put(key, bitmap)
                true
            } else {
                failed.add(key)
                false
            }
        } finally {
            inFlight.remove(key)
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MapPickerSheet(
    initialLat: Double,
    initialLng: Double,
    isGlobalFakeLocationEnabled: Boolean = false,
    onDismiss: () -> Unit,
    onConfirm: (lat: Double, lng: Double) -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val context = LocalContext.current
    val density = LocalDensity.current
    val focusManager = LocalFocusManager.current
    val keyboardController = LocalSoftwareKeyboardController.current
    val scope = rememberCoroutineScope()
    val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)

    // True WGS-84 coordinates are always our single source of truth
    var wgsLat by remember(initialLat) { mutableDoubleStateOf(initialLat.coerceIn(-85.0511, 85.0511)) }
    var wgsLng by remember(initialLng) { mutableDoubleStateOf(initialLng.coerceIn(-180.0, 180.0)) }
    var zoom by remember { mutableIntStateOf(14) }
    var pinchScale by remember { mutableFloatStateOf(1f) }
    var isTouchingMap by remember { mutableStateOf(false) }

    var tileSource by remember(initialLat, initialLng) {
        mutableStateOf(
            if (GeoCoordConverter.isOutOfChina(initialLat, initialLng)) {
                MapTileSource.OSM
            } else {
                MapTileSource.AMAP
            }
        )
    }

    var viewportSize by remember { mutableStateOf(IntSize.Zero) }
    var tileTick by remember { mutableIntStateOf(0) }
    var hasLoadFailure by remember { mutableStateOf(false) }
    var isLocating by remember { mutableStateOf(false) }
    var locateStatusText by remember { mutableStateOf<String?>(null) }

    var searchQuery by remember { mutableStateOf("") }
    var searchTrigger by remember { mutableIntStateOf(0) }
    var lastImmediateTrigger by remember { mutableIntStateOf(0) }
    var searchResults by remember { mutableStateOf<List<PlaceSearchResult>>(emptyList()) }
    var isSearching by remember { mutableStateOf(false) }
    var hasSearchedEmpty by remember { mutableStateOf(false) }

    var manualPlaceOverride by remember { mutableStateOf<PlaceInfo?>(null) }
    var footerPlace by remember(initialLat, initialLng) {
        mutableStateOf(PlaceNameResolver.getCached(context, initialLat, initialLng))
    }
    var isResolvingFooter by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        MapTileMemoryCache.clearFailed()
        tileTick++
    }

    LaunchedEffect(locateStatusText) {
        if (locateStatusText != null) {
            delay(3500)
            locateStatusText = null
        }
    }

    LaunchedEffect(searchQuery, searchTrigger) {
        val q = searchQuery.trim()
        if (q.isEmpty()) {
            searchResults = emptyList()
            isSearching = false
            hasSearchedEmpty = false
            return@LaunchedEffect
        }
        isSearching = true
        hasSearchedEmpty = false
        if (searchTrigger == lastImmediateTrigger) {
            delay(450)
        } else {
            lastImmediateTrigger = searchTrigger
        }
        val results = runCatching { PlaceNameResolver.search(context, q, limit = 6) }.getOrDefault(emptyList())
        searchResults = results.take(5)
        isSearching = false
        hasSearchedEmpty = results.isEmpty()
    }

    LaunchedEffect(wgsLat, wgsLng, isTouchingMap) {
        if (isTouchingMap) {
            manualPlaceOverride = null
            return@LaunchedEffect
        }
        val override = manualPlaceOverride
        if (override != null) {
            footerPlace = override
            isResolvingFooter = false
            return@LaunchedEffect
        }
        val cached = PlaceNameResolver.getCached(context, wgsLat, wgsLng)
        if (cached != null) {
            footerPlace = cached
            isResolvingFooter = false
            return@LaunchedEffect
        }
        isResolvingFooter = true
        delay(400)
        val resolved = runCatching { PlaceNameResolver.resolve(context, wgsLat, wgsLng) }.getOrNull()
        footerPlace = resolved
        isResolvingFooter = false
    }

    val tileDisplayPx = with(density) { 256.dp.toPx() }
    val displayPoint = remember(wgsLat, wgsLng, tileSource) {
        if (tileSource.usesGcj02) {
            GeoCoordConverter.wgs84ToGcj02(wgsLat, wgsLng)
        } else {
            GeoPoint(wgsLat, wgsLng)
        }
    }

    val (centerWorldX, centerWorldY) = remember(displayPoint, zoom, tileDisplayPx) {
        GeoCoordConverter.latLngToWorldPixel(
            lat = displayPoint.lat,
            lng = displayPoint.lng,
            zoom = zoom,
            tileSize = tileDisplayPx.toDouble()
        )
    }

    val hasVisibleCachedTiles = remember(centerWorldX, centerWorldY, zoom, tileSource, viewportSize, tileTick) {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) {
            false
        } else {
            val numTiles = 1 shl zoom
            val halfW = viewportSize.width / 2.0
            val halfH = viewportSize.height / 2.0
            val minTx = floor((centerWorldX - halfW) / tileDisplayPx).toInt() - 1
            val maxTx = ceil((centerWorldX + halfW) / tileDisplayPx).toInt()
            val minTy = (floor((centerWorldY - halfH) / tileDisplayPx).toInt() - 1).coerceAtLeast(0)
            val maxTy = ceil((centerWorldY + halfH) / tileDisplayPx).toInt().coerceAtMost(numTiles - 1)
            var found = false
            outer@ for (ty in minTy..maxTy) {
                for (rawTx in minTx..maxTx) {
                    val tx = ((rawTx % numTiles) + numTiles) % numTiles
                    if (MapTileMemoryCache.get("${tileSource.name}/$zoom/$tx/$ty") != null) {
                        found = true
                        break@outer
                    }
                }
            }
            found
        }
    }

    val openNetworkSettings: () -> Unit = {
        runCatching {
            val intent = Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                Uri.fromParts("package", context.packageName, null)
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        }
    }

    val retryLoadTiles: () -> Unit = {
        MapTileMemoryCache.clearFailed()
        hasLoadFailure = false
        tileTick++
    }

    // Trigger async fetch for visible tiles whenever viewport, center, zoom, or source changes
    LaunchedEffect(centerWorldX, centerWorldY, zoom, tileSource, viewportSize, tileTick) {
        if (viewportSize.width <= 0 || viewportSize.height <= 0) return@LaunchedEffect
        val numTiles = 1 shl zoom
        val halfW = viewportSize.width / 2.0
        val halfH = viewportSize.height / 2.0
        val minTx = floor((centerWorldX - halfW) / tileDisplayPx).toInt() - 1
        val maxTx = ceil((centerWorldX + halfW) / tileDisplayPx).toInt()
        val minTy = (floor((centerWorldY - halfH) / tileDisplayPx).toInt() - 1).coerceAtLeast(0)
        val maxTy = ceil((centerWorldY + halfH) / tileDisplayPx).toInt().coerceAtMost(numTiles - 1)

        for (ty in minTy..maxTy) {
            for (rawTx in minTx..maxTx) {
                val tx = ((rawTx % numTiles) + numTiles) % numTiles
                val key = "${tileSource.name}/$zoom/$tx/$ty"
                if (MapTileMemoryCache.get(key) == null &&
                    !MapTileMemoryCache.isInFlight(key) &&
                    !MapTileMemoryCache.isFailed(key)
                ) {
                    val url = tileSource.tileUrl(zoom, tx, ty)
                    scope.launch {
                        val loaded = MapTileMemoryCache.fetchTile(key, url)
                        if (loaded) {
                            hasLoadFailure = false
                            tileTick++
                        } else if (MapTileMemoryCache.isFailed(key)) {
                            hasLoadFailure = true
                        }
                    }
                }
            }
        }
    }

    val pinLift by animateDpAsState(
        targetValue = if (isTouchingMap) 8.dp else 0.dp,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = 480f),
        label = "mapPinLift"
    )

    val screenHeightDp = LocalConfiguration.current.screenHeightDp.dp
    val mapViewportHeight = (screenHeightDp * 0.44f).coerceIn(220.dp, 360.dp)
    val pinPath = remember { Path() }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = sheetState,
        sheetGesturesEnabled = false,
        dragHandle = null,
        containerColor = PermPalette.glassSheet(isDark),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        EnableSheetWindowBlur()
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .imePadding()
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // 1. Header: 取消 | 选择虚拟位置 | 确认位置
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 2.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "取消",
                    style = MaterialTheme.typography.titleMedium,
                    color = PermPalette.textSecondary(isDark),
                    modifier = Modifier
                        .clip(RoundedCornerShape(10.dp))
                        .clickable(onClick = onDismiss)
                        .padding(horizontal = 8.dp, vertical = 6.dp)
                )

                Text(
                    text = "选择虚拟位置",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = PermPalette.textPrimary(isDark)
                )

                SoftPill(
                    text = "确认位置",
                    bg = accent,
                    textColor = Color.White,
                    onClick = { onConfirm(wgsLat, wgsLng) }
                )
            }

            // 1b. Place Search Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                CleanSearchBar(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = "搜索城市、地标或街道",
                    modifier = Modifier.weight(1f)
                )
                if (searchQuery.isNotBlank()) {
                    SoftPill(
                        text = if (isSearching) "搜索中" else "搜索",
                        bg = accent,
                        textColor = Color.White,
                        onClick = {
                            if (searchQuery.isNotBlank()) {
                                focusManager.clearFocus()
                                keyboardController?.hide()
                                searchTrigger++
                            }
                        }
                    )
                }
            }

            // 2. Map Tile Source Switcher
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                BentoSelectableOptionPill(
                    label = "高德地图（国内快）",
                    selected = tileSource == MapTileSource.AMAP,
                    onClick = {
                        tileSource = MapTileSource.AMAP
                        hasLoadFailure = false
                        tileTick++
                    },
                    modifier = Modifier.weight(1f)
                )
                BentoSelectableOptionPill(
                    label = "OSM（国际）",
                    selected = tileSource == MapTileSource.OSM,
                    onClick = {
                        tileSource = MapTileSource.OSM
                        hasLoadFailure = false
                        tileTick++
                    },
                    modifier = Modifier.weight(1f)
                )
            }

            // 3. Quick City Jump Chips
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                MAP_CITY_JUMPS.forEach { city ->
                    val isNearCity = kotlin.math.abs(wgsLat - city.wgsLat) < 0.08 &&
                        kotlin.math.abs(wgsLng - city.wgsLng) < 0.08
                    QuietChip(
                        label = city.name,
                        selected = isNearCity,
                        onClick = {
                            manualPlaceOverride = null
                            wgsLat = city.wgsLat
                            wgsLng = city.wgsLng
                            zoom = 13
                            pinchScale = 1f
                            if (tileSource != city.suggestedSource) {
                                tileSource = city.suggestedSource
                                hasLoadFailure = false
                            }
                            tileTick++
                        }
                    )
                }
            }

            // 4. Interactive Slippy-Map Viewport (420dp, rounded-22dp, clipped, specular glass rim)
            val mapShape = RoundedCornerShape(22.dp)
            val placeholderBg = if (isDark) Color(0xFF101726) else Color(0xFFE8EEF8)
            val gridLineColor = if (isDark) Color.White.copy(alpha = 0.06f) else Color(0xFF4353E8).copy(alpha = 0.07f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 220.dp, max = 360.dp)
                    .height(mapViewportHeight)
                    .clip(mapShape)
                    .background(placeholderBg, mapShape)
                    .border(1.dp, PermPalette.specularBorderBrush(isDark), mapShape)
                    .onSizeChanged { viewportSize = it }
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent()
                                val anyPressed = event.changes.any { it.pressed }
                                if (isTouchingMap != anyPressed) {
                                    isTouchingMap = anyPressed
                                    if (!anyPressed && pinchScale != 1f) {
                                        if (pinchScale >= 1.35f && zoom < MAX_MAP_ZOOM) {
                                            zoom++
                                        } else if (pinchScale <= 0.75f && zoom > MIN_MAP_ZOOM) {
                                            zoom--
                                        }
                                        pinchScale = 1f
                                    }
                                }
                            }
                        }
                    }
                    .pointerInput(tileSource, tileDisplayPx) {
                        detectTransformGestures { _, pan, zoomChange, _ ->
                            if (zoomChange != 1f) {
                                var nextScale = (pinchScale * zoomChange).coerceIn(0.5f, 2.0f)
                                if (nextScale >= 1.55f && zoom < MAX_MAP_ZOOM) {
                                    zoom++
                                    nextScale /= 2f
                                } else if (nextScale <= 0.64f && zoom > MIN_MAP_ZOOM) {
                                    zoom--
                                    nextScale *= 2f
                                }
                                pinchScale = nextScale
                            }
                            if (pan != Offset.Zero) {
                                val curDisplay = if (tileSource.usesGcj02) {
                                    GeoCoordConverter.wgs84ToGcj02(wgsLat, wgsLng)
                                } else {
                                    GeoPoint(wgsLat, wgsLng)
                                }
                                val (cx, cy) = GeoCoordConverter.latLngToWorldPixel(
                                    curDisplay.lat,
                                    curDisplay.lng,
                                    zoom,
                                    tileDisplayPx.toDouble()
                                )
                                val effScale = pinchScale.coerceAtLeast(0.5f)
                                val nextDisplay = GeoCoordConverter.worldPixelToLatLng(
                                    px = cx - pan.x / effScale,
                                    py = cy - pan.y / effScale,
                                    zoom = zoom,
                                    tileSize = tileDisplayPx.toDouble()
                                )
                                val nextWgs = if (tileSource.usesGcj02) {
                                    GeoCoordConverter.gcj02ToWgs84(nextDisplay.lat, nextDisplay.lng)
                                } else {
                                    nextDisplay
                                }
                                wgsLat = nextWgs.lat
                                wgsLng = nextWgs.lng
                            }
                        }
                    }
            ) {
                // Slippy-Map Tile Canvas
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .graphicsLayer {
                            scaleX = pinchScale
                            scaleY = pinchScale
                        }
                ) {
                    // Read tileTick to invalidate Canvas as tiles finish decoding
                    val unusedTick = tileTick
                    if (unusedTick < 0) return@Canvas

                    // Subtle architectural placeholder grid
                    val gridStep = 32.dp.toPx()
                    var gx = 0f
                    while (gx < size.width) {
                        drawLine(gridLineColor, Offset(gx, 0f), Offset(gx, size.height), strokeWidth = 1f)
                        gx += gridStep
                    }
                    var gy = 0f
                    while (gy < size.height) {
                        drawLine(gridLineColor, Offset(0f, gy), Offset(size.width, gy), strokeWidth = 1f)
                        gy += gridStep
                    }

                    val numTiles = 1 shl zoom
                    val halfW = size.width / 2.0
                    val halfH = size.height / 2.0
                    val minTx = floor((centerWorldX - halfW) / tileDisplayPx).toInt() - 1
                    val maxTx = ceil((centerWorldX + halfW) / tileDisplayPx).toInt()
                    val minTy = (floor((centerWorldY - halfH) / tileDisplayPx).toInt() - 1).coerceAtLeast(0)
                    val maxTy = ceil((centerWorldY + halfH) / tileDisplayPx).toInt().coerceAtMost(numTiles - 1)
                    val tileIntSize = IntSize(tileDisplayPx.roundToInt() + 1, tileDisplayPx.roundToInt() + 1)

                    for (ty in minTy..maxTy) {
                        for (rawTx in minTx..maxTx) {
                            val tx = ((rawTx % numTiles) + numTiles) % numTiles
                            val key = "${tileSource.name}/$zoom/$tx/$ty"
                            val bmp = MapTileMemoryCache.get(key)
                            if (bmp != null) {
                                val screenX = (rawTx * tileDisplayPx - (centerWorldX - halfW)).roundToInt()
                                val screenY = (ty * tileDisplayPx - (centerWorldY - halfH)).roundToInt()
                                drawImage(
                                    image = bmp,
                                    dstOffset = IntOffset(screenX, screenY),
                                    dstSize = tileIntSize
                                )
                            }
                        }
                    }
                }

                // Center Pin Reticle (Fixed at exact viewport center, lifts smoothly while dragging)
                Box(
                    modifier = Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center
                ) {
                    // Ground contact shadow dot
                    Box(
                        modifier = Modifier
                            .size(if (isTouchingMap) 10.dp else 7.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = if (isTouchingMap) 0.24f else 0.36f))
                    )
                    // Sculpted teardrop pin resting tip on exact center
                    Canvas(
                        modifier = Modifier
                            .graphicsLayer {
                                translationY = (-18.dp - pinLift).toPx()
                            }
                            .size(34.dp, 40.dp)
                    ) {
                        val cx = size.width / 2f
                        val r = size.width * 0.40f
                        val headCy = r + 2.dp.toPx()
                        val tipY = size.height - 2.dp.toPx()

                        pinPath.reset()
                        pinPath.moveTo(cx, tipY)
                        pinPath.cubicTo(
                            cx - r * 0.25f, tipY - r * 0.65f,
                            cx - r, headCy + r * 0.55f,
                            cx - r, headCy
                        )
                        pinPath.cubicTo(
                            cx - r, headCy - r * 0.58f,
                            cx - r * 0.58f, headCy - r,
                            cx, headCy - r
                        )
                        pinPath.cubicTo(
                            cx + r * 0.58f, headCy - r,
                            cx + r, headCy - r * 0.58f,
                            cx + r, headCy
                        )
                        pinPath.cubicTo(
                            cx + r, headCy + r * 0.55f,
                            cx + r * 0.25f, tipY - r * 0.65f,
                            cx, tipY
                        )
                        pinPath.close()
                        drawPath(pinPath, color = Color(0xFF4353E8))
                        drawCircle(color = Color.White, radius = r * 0.42f, center = Offset(cx, headCy))
                    }
                }

                // Top-left zoom source badge
                SoftPill(
                    text = "${tileSource.label} · Z$zoom",
                    bg = if (isDark) Color(0xCC131A2C) else Color(0xE6FFFFFF),
                    textColor = PermPalette.textPrimary(isDark),
                    modifier = Modifier
                        .align(Alignment.TopStart)
                        .padding(10.dp)
                )

                // Frosted error overlay (centered when no tiles loaded; compact bottom banner if partial)
                if (hasLoadFailure && !hasVisibleCachedTiles) {
                    BentoCard(
                        modifier = Modifier
                            .align(Alignment.Center)
                            .padding(horizontal = 20.dp),
                        contentPadding = PaddingValues(18.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            TintedIconBox(
                                icon = PermIcons.ShieldAlert,
                                tint = ModeColors.pillTextFor(PermMode.IGNORE, isDark),
                                bg = ModeColors.pillBgFor(PermMode.IGNORE, isDark),
                                size = 36.dp,
                                cornerRadius = 11.dp
                            )
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Text(
                                    text = "无法加载地图瓦片",
                                    style = MaterialTheme.typography.titleMedium,
                                    fontWeight = FontWeight.Bold,
                                    color = PermPalette.textPrimary(isDark)
                                )
                                Text(
                                    text = "请检查网络连接，或确认已在系统设置中允许 PermGuard 联网",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PermPalette.textSecondary(isDark)
                                )
                            }
                        }
                        Spacer(Modifier.height(14.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            PrimaryPillButton(
                                text = "去开启联网",
                                onClick = openNetworkSettings,
                                modifier = Modifier.weight(1.25f)
                            )
                            SecondaryPillButton(
                                text = "重试",
                                onClick = retryLoadTiles,
                                modifier = Modifier.weight(0.75f)
                            )
                        }
                    }
                } else if (hasLoadFailure) {
                    BentoCard(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(start = 10.dp, end = 64.dp, bottom = 10.dp),
                        contentPadding = PaddingValues(12.dp)
                    ) {
                        Text(
                            text = "无法加载地图瓦片",
                            style = MaterialTheme.typography.labelLarge,
                            fontWeight = FontWeight.Bold,
                            color = PermPalette.textPrimary(isDark)
                        )
                        Spacer(Modifier.height(2.dp))
                        Text(
                            text = "请检查网络连接，或确认已在系统设置中允许 PermGuard 联网",
                            style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                            color = PermPalette.textSecondary(isDark)
                        )
                        Spacer(Modifier.height(8.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SoftPill(
                                text = "去开启联网",
                                bg = accent,
                                textColor = Color.White,
                                onClick = openNetworkSettings
                            )
                            SoftPill(
                                text = "重试",
                                bg = PermPalette.cardHigh(isDark),
                                textColor = PermPalette.textPrimary(isDark),
                                onClick = retryLoadTiles
                            )
                        }
                    }
                }

                // Bottom-center brief locate status pill
                val statusMsg = locateStatusText
                if (statusMsg != null && !hasLoadFailure) {
                    SoftPill(
                        text = statusMsg,
                        bg = if (isDark) Color(0xE0131A2C) else Color(0xF0FFFFFF),
                        textColor = PermPalette.textPrimary(isDark),
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .padding(start = 12.dp, end = 64.dp, bottom = 12.dp)
                    )
                }

                // Bottom-right floating Locate + Zoom Glass Pill Buttons
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MapLocateCircleButton(
                        loading = isLocating,
                        onClick = {
                            if (isLocating) return@MapLocateCircleButton
                            isLocating = true
                            locateStatusText = null
                            scope.launch {
                                val locResult = runCatching { queryCurrentDeviceLocationWgs84() }
                                    .getOrDefault(DeviceLocationResult.Unavailable)
                                isLocating = false
                                when (locResult) {
                                    is DeviceLocationResult.Found -> {
                                        val found = locResult.point
                                        manualPlaceOverride = null
                                        tileSource = if (GeoCoordConverter.isOutOfChina(found.lat, found.lng)) {
                                            MapTileSource.OSM
                                        } else {
                                            MapTileSource.AMAP
                                        }
                                        wgsLat = found.lat
                                        wgsLng = found.lng
                                        zoom = 15
                                        pinchScale = 1f
                                        hasLoadFailure = false
                                        tileTick++
                                        locateStatusText = if (isGlobalFakeLocationEnabled) {
                                            "已获取系统坐标（如已开全局模拟请先关闭）"
                                        } else {
                                            "已定位到当前位置"
                                        }
                                    }
                                    DeviceLocationResult.NoPermission -> {
                                        locateStatusText = "需要 Root 或 Shizuku 权限以读取当前位置"
                                    }
                                    DeviceLocationResult.Unavailable -> {
                                        locateStatusText = "暂无最近定位记录，请先手动拖动选点"
                                    }
                                }
                            }
                        }
                    )
                    MapZoomCircleButton(
                        symbol = "+",
                        enabled = zoom < MAX_MAP_ZOOM,
                        onClick = {
                            if (zoom < MAX_MAP_ZOOM) {
                                zoom++
                                pinchScale = 1f
                            }
                        }
                    )
                    MapZoomCircleButton(
                        symbol = "−",
                        enabled = zoom > MIN_MAP_ZOOM,
                        onClick = {
                            if (zoom > MIN_MAP_ZOOM) {
                                zoom--
                                pinchScale = 1f
                            }
                        }
                    )
                }

                // Floating Search Results Dropdown directly over top of map viewport
                if (searchQuery.isNotBlank() && (isSearching || searchResults.isNotEmpty() || hasSearchedEmpty)) {
                    BentoCard(
                        modifier = Modifier
                            .align(Alignment.TopCenter)
                            .padding(horizontal = 10.dp, vertical = 10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        when {
                            isSearching && searchResults.isEmpty() -> {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(vertical = 8.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    CircularProgressIndicator(
                                        modifier = Modifier.size(16.dp),
                                        strokeWidth = 2.dp,
                                        color = accent
                                    )
                                    Text(
                                        text = "正在搜索「${searchQuery.trim()}」…",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = PermPalette.textSecondary(isDark),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                }
                            }
                            searchResults.isNotEmpty() -> {
                                searchResults.forEachIndexed { idx, result ->
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                wgsLat = result.lat
                                                wgsLng = result.lng
                                                tileSource = if (GeoCoordConverter.isOutOfChina(result.lat, result.lng)) {
                                                    MapTileSource.OSM
                                                } else {
                                                    MapTileSource.AMAP
                                                }
                                                zoom = 15
                                                pinchScale = 1f
                                                hasLoadFailure = false
                                                tileTick++
                                                val shortTitle = result.name.ifBlank { result.subtitle }
                                                val fullTitle = listOf(result.subtitle, result.name)
                                                    .filter { it.isNotBlank() }
                                                    .distinct()
                                                    .joinToString(" · ")
                                                    .ifBlank { shortTitle }
                                                val pickedInfo = PlaceInfo(
                                                    shortName = shortTitle,
                                                    fullAddress = fullTitle
                                                )
                                                manualPlaceOverride = pickedInfo
                                                footerPlace = pickedInfo
                                                isResolvingFooter = false
                                                searchQuery = ""
                                                searchResults = emptyList()
                                                hasSearchedEmpty = false
                                                focusManager.clearFocus()
                                                keyboardController?.hide()
                                            }
                                            .padding(horizontal = 4.dp, vertical = 8.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                                    ) {
                                        Icon(
                                            imageVector = PermIcons.LocationPin,
                                            contentDescription = null,
                                            tint = accent,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = result.name,
                                                style = MaterialTheme.typography.titleSmall.copy(fontSize = 14.sp),
                                                fontWeight = FontWeight.SemiBold,
                                                color = PermPalette.textPrimary(isDark),
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis
                                            )
                                            if (result.subtitle.isNotBlank()) {
                                                Text(
                                                    text = result.subtitle,
                                                    style = MaterialTheme.typography.bodySmall.copy(fontSize = 11.5.sp),
                                                    color = PermPalette.textSecondary(isDark),
                                                    maxLines = 1,
                                                    overflow = TextOverflow.Ellipsis
                                                )
                                            }
                                        }
                                    }
                                    if (idx < searchResults.lastIndex) {
                                        HairlineDivider(startIndent = 30.dp)
                                    }
                                }
                            }
                            hasSearchedEmpty -> {
                                Text(
                                    text = "未找到「${searchQuery.trim()}」相关地点，可尝试输入城市名或地标名",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PermPalette.textSecondary(isDark),
                                    modifier = Modifier.padding(vertical = 8.dp)
                                )
                            }
                        }
                    }
                }
            }

            // 5. Live Place Name + Subtle WGS-84 Readout Footer
            val resolvedFooter = footerPlace
            val primaryPlaceText = resolvedFooter?.fullAddress?.takeIf { it.isNotBlank() }
                ?: resolvedFooter?.shortName?.takeIf { it.isNotBlank() }
                ?: if (isTouchingMap || isResolvingFooter) {
                    "正在解析位置…"
                } else {
                    formatLocationShort(wgsLat, wgsLng)
                }
            InsetTile(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(
                        imageVector = PermIcons.LocationPin,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(17.dp)
                    )
                    Text(
                        text = primaryPlaceText,
                        style = MaterialTheme.typography.titleMedium.copy(fontSize = 15.sp),
                        fontWeight = FontWeight.Bold,
                        color = PermPalette.textPrimary(isDark),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(Modifier.height(4.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = String.format(Locale.US, "%.5f, %.5f", wgsLat, wgsLng),
                        style = MonoStyle.copy(fontSize = 11.5.sp),
                        color = PermPalette.textSecondary(isDark).copy(alpha = 0.8f),
                        maxLines = 1
                    )
                    SoftPill(
                        text = "WGS-84",
                        bg = PermPalette.accentSoft(isDark),
                        textColor = accent
                    )
                }
            }
        }
    }
}

@Composable
private fun MapLocateCircleButton(
    loading: Boolean,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val accent = PermPalette.accent(isDark)
    val interaction = remember { MutableInteractionSource() }
    val bg = if (isDark) Color(0xD9161D30) else Color(0xEBFFFFFF)
    val border = if (isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.92f)

    Box(
        modifier = Modifier
            .size(40.dp)
            .liquidPressScale(interaction)
            .shadow(
                elevation = if (isDark) 4.dp else 6.dp,
                shape = CircleShape,
                clip = false,
                ambientColor = Color.Black.copy(alpha = 0.14f),
                spotColor = Color.Black.copy(alpha = 0.16f)
            )
            .clip(CircleShape)
            .background(bg, CircleShape)
            .border(1.dp, border, CircleShape)
            .clickable(
                enabled = !loading,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 2.dp,
                color = accent
            )
        } else {
            Canvas(modifier = Modifier.size(19.dp)) {
                val c = Offset(size.width / 2f, size.height / 2f)
                val ringR = size.minDimension * 0.30f
                val outerR = size.minDimension * 0.46f
                val strokeW = 1.7.dp.toPx()
                drawCircle(
                    color = accent,
                    radius = ringR,
                    center = c,
                    style = Stroke(width = strokeW)
                )
                drawCircle(
                    color = accent,
                    radius = size.minDimension * 0.10f,
                    center = c
                )
                drawLine(accent, Offset(c.x, c.y - outerR), Offset(c.x, c.y - ringR), strokeW, StrokeCap.Round)
                drawLine(accent, Offset(c.x, c.y + ringR), Offset(c.x, c.y + outerR), strokeW, StrokeCap.Round)
                drawLine(accent, Offset(c.x - outerR, c.y), Offset(c.x - ringR, c.y), strokeW, StrokeCap.Round)
                drawLine(accent, Offset(c.x + ringR, c.y), Offset(c.x + outerR, c.y), strokeW, StrokeCap.Round)
            }
        }
    }
}

@Composable
private fun MapZoomCircleButton(
    symbol: String,
    enabled: Boolean,
    onClick: () -> Unit
) {
    val isDark = LocalIsDarkTheme.current
    val interaction = remember { MutableInteractionSource() }
    val bg = if (isDark) Color(0xD9161D30) else Color(0xEBFFFFFF)
    val border = if (isDark) Color.White.copy(alpha = 0.22f) else Color.White.copy(alpha = 0.92f)
    val textColor = if (enabled) {
        PermPalette.textPrimary(isDark)
    } else {
        PermPalette.textSecondary(isDark).copy(alpha = 0.45f)
    }

    Box(
        modifier = Modifier
            .size(40.dp)
            .liquidPressScale(interaction)
            .clip(CircleShape)
            .background(bg, CircleShape)
            .border(1.dp, border, CircleShape)
            .clickable(
                enabled = enabled,
                interactionSource = interaction,
                indication = null,
                onClick = onClick
            ),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = symbol,
            fontSize = 20.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.SemiBold,
            color = textColor
        )
    }
}
