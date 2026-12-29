package com.permguard.app.model

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sinh
import kotlin.math.sqrt
import kotlin.math.tan

data class GeoPoint(
    val lat: Double,
    val lng: Double
)

enum class MapTileSource(
    val label: String,
    val usesGcj02: Boolean
) {
    AMAP("高德地图", usesGcj02 = true),
    OSM("OpenStreetMap", usesGcj02 = false);

    fun tileUrl(z: Int, x: Int, y: Int): String = when (this) {
        AMAP -> "https://webrd0${((x + y) and 3) + 1}.is.autonavi.com/appmaptile?lang=zh_cn&size=1&scale=2&style=8&x=$x&y=$y&z=$z"
        OSM -> "https://tile.openstreetmap.org/$z/$x/$y.png"
    }
}

/**
 * Pure-Kotlin coordinate converter (WGS-84 <-> GCJ-02) and Web Mercator (EPSG:3857)
 * slippy-map math with zero external SDK dependencies.
 */
object GeoCoordConverter {

    private const val AXIS_A = 6378245.0
    private const val EE = 0.00669342162296594323
    private const val MAX_MERCATOR_LAT = 85.0511

    fun isOutOfChina(lat: Double, lng: Double): Boolean {
        return lng < 72.004 || lng > 137.8347 || lat < 0.8293 || lat > 55.8271
    }

    private fun transformLat(x: Double, y: Double): Double {
        var ret = -100.0 + 2.0 * x + 3.0 * y + 0.2 * y * y + 0.1 * x * y + 0.2 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(y * PI) + 40.0 * sin(y / 3.0 * PI)) * 2.0 / 3.0
        ret += (160.0 * sin(y / 12.0 * PI) + 320.0 * sin(y * PI / 30.0)) * 2.0 / 3.0
        return ret
    }

    private fun transformLng(x: Double, y: Double): Double {
        var ret = 300.0 + x + 2.0 * y + 0.1 * x * x + 0.1 * x * y + 0.1 * sqrt(abs(x))
        ret += (20.0 * sin(6.0 * x * PI) + 20.0 * sin(2.0 * x * PI)) * 2.0 / 3.0
        ret += (20.0 * sin(x * PI) + 40.0 * sin(x / 3.0 * PI)) * 2.0 / 3.0
        ret += (150.0 * sin(x / 12.0 * PI) + 300.0 * sin(x / 30.0 * PI)) * 2.0 / 3.0
        return ret
    }

    private fun delta(lat: Double, lng: Double): GeoPoint {
        var dLat = transformLat(lng - 105.0, lat - 35.0)
        var dLng = transformLng(lng - 105.0, lat - 35.0)
        val radLat = lat / 180.0 * PI
        var magic = sin(radLat)
        magic = 1.0 - EE * magic * magic
        val sqrtMagic = sqrt(magic)
        dLat = (dLat * 180.0) / ((AXIS_A * (1.0 - EE)) / (magic * sqrtMagic) * PI)
        dLng = (dLng * 180.0) / (AXIS_A / sqrtMagic * cos(radLat) * PI)
        return GeoPoint(dLat, dLng)
    }

    /**
     * Converts true GPS (WGS-84) coordinates to Chinese Mars (GCJ-02) coordinates.
     * Coordinates outside mainland China pass through unchanged.
     */
    fun wgs84ToGcj02(lat: Double, lng: Double): GeoPoint {
        if (isOutOfChina(lat, lng)) return GeoPoint(lat, lng)
        val d = delta(lat, lng)
        return GeoPoint(lat + d.lat, lng + d.lng)
    }

    /**
     * High-precision iterative inverse from GCJ-02 back to true WGS-84 (< 0.5m accuracy).
     * Coordinates outside mainland China pass through unchanged.
     */
    fun gcj02ToWgs84(lat: Double, lng: Double): GeoPoint {
        if (isOutOfChina(lat, lng)) return GeoPoint(lat, lng)
        var wgsLat = lat
        var wgsLng = lng
        for (i in 0 until 8) {
            val gcj = wgs84ToGcj02(wgsLat, wgsLng)
            val errLat = gcj.lat - lat
            val errLng = gcj.lng - lng
            wgsLat -= errLat
            wgsLng -= errLng
            if (abs(errLat) < 1e-8 && abs(errLng) < 1e-8) break
        }
        return GeoPoint(wgsLat, wgsLng)
    }

    /**
     * Converts geographic (lat, lng) into Web Mercator world pixel coordinates at [zoom].
     */
    fun latLngToWorldPixel(
        lat: Double,
        lng: Double,
        zoom: Int,
        tileSize: Double = 256.0
    ): Pair<Double, Double> {
        val clampedLat = lat.coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        val worldSize = tileSize * 2.0.pow(zoom.coerceIn(0, 22))
        val x = ((lng + 180.0) / 360.0) * worldSize
        val latRad = clampedLat * PI / 180.0
        val sinLat = sin(latRad)
        val yNorm = 0.5 - ln((1.0 + sinLat) / (1.0 - sinLat)) / (4.0 * PI)
        val y = yNorm.coerceIn(0.0, 1.0) * worldSize
        return x to y
    }

    /**
     * Converts Web Mercator world pixel coordinates at [zoom] back into geographic (lat, lng),
     * clamping latitude cleanly to ±85.0511 and wrapping longitude to [-180, 180).
     */
    fun worldPixelToLatLng(
        px: Double,
        py: Double,
        zoom: Int,
        tileSize: Double = 256.0
    ): GeoPoint {
        val worldSize = tileSize * 2.0.pow(zoom.coerceIn(0, 22))
        val rawLng = (px / worldSize) * 360.0 - 180.0
        var wrappedLng = ((rawLng + 180.0) % 360.0 + 360.0) % 360.0 - 180.0
        if (wrappedLng >= 180.0) wrappedLng -= 360.0

        val yNorm = (py / worldSize).coerceIn(0.0, 1.0)
        val n = PI - 2.0 * PI * yNorm
        val lat = (180.0 / PI * atan(sinh(n))).coerceIn(-MAX_MERCATOR_LAT, MAX_MERCATOR_LAT)
        return GeoPoint(lat, wrappedLng)
    }
}
