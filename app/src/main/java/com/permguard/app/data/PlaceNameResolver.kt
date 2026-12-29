package com.permguard.app.data

import android.content.Context
import android.location.Address
import android.location.Geocoder
import android.os.Build
import android.util.LruCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import kotlin.coroutines.resume
import kotlin.math.roundToLong

data class PlaceInfo(
    val shortName: String,
    val fullAddress: String
)

data class PlaceSearchResult(
    val name: String,        // concise title, e.g. "王府井大街" or "东方明珠"
    val subtitle: String,    // district/city, e.g. "北京市东城区"
    val lat: Double,         // TRUE WGS-84
    val lng: Double          // TRUE WGS-84
)

/**
 * Zero-API-key reverse & forward geocoder with in-memory LruCache + SharedPreferences cache.
 * Uses Android's built-in Geocoder first, falling back cleanly to OpenStreetMap Nominatim.
 */
object PlaceNameResolver {

    private const val PREFS_NAME = "permguard_place_cache"
    private const val CACHE_SEP = "\u001F"
    private const val MAX_MEMORY_ENTRIES = 48
    private const val MAX_DISK_ENTRIES = 128
    private const val USER_AGENT = "PermGuard/1.0 (Android)"
    private const val GEOCODER_REVERSE_TIMEOUT_MS = 3_500L
    private const val GEOCODER_SEARCH_TIMEOUT_MS = 4_000L
    private const val NOMINATIM_REVERSE_TIMEOUT_MS = 4_000
    private const val NOMINATIM_SEARCH_TIMEOUT_MS = 4_500

    private val PLUS_CODE_REGEX = Regex("^[23456789CFGHJMPQRVWX]{2,8}\\+[23456789CFGHJMPQRVWX]{2,4}$", RegexOption.IGNORE_CASE)
    private val LEADING_PLUS_CODE_REGEX = Regex("^[23456789CFGHJMPQRVWX]{2,8}\\+[23456789CFGHJMPQRVWX]{2,4}\\s+", RegexOption.IGNORE_CASE)
    private val PURE_NUMBER_OR_PUNCT_REGEX = Regex("^[\\d\\s.,\\-+/#:]+$")
    private val HOUSE_NUMBER_REGEX = Regex("^\\d+(-\\d+)?[号弄栋座室]?$")
    private val COORD_STRING_REGEX = Regex("^-?\\d+\\.\\d+\\s*,\\s*-?\\d+\\.\\d+$")
    private val ASCII_LATIN_REGEX = Regex("[A-Za-z]")

    private val jsonParser = Json { ignoreUnknownKeys = true }

    // Lazy so pure-JVM unit tests calling formatPlaceNames / parseNominatimSearchJson never hit android.util.LruCache stub.
    private val memoryCache: LruCache<String, PlaceInfo> by lazy {
        LruCache(MAX_MEMORY_ENTRIES)
    }

    fun cacheKey(lat: Double, lng: Double): String =
        String.format(Locale.US, "%.4f,%.4f", lat, lng)

    /**
     * Synchronous cache lookup (LruCache -> SharedPreferences) so UI can render place names immediately on reopen.
     */
    fun getCached(context: Context, lat: Double, lng: Double): PlaceInfo? {
        val key = cacheKey(lat, lng)
        runCatching { memoryCache.get(key) }.getOrNull()?.let { return it }

        val raw = runCatching {
            context.applicationContext
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                .getString(key, null)
        }.getOrNull() ?: return null

        val parsed = deserializeCacheValue(raw) ?: return null
        runCatching { memoryCache.put(key, parsed) }
        return parsed
    }

    /**
     * Reverse-geocodes a WGS-84 coordinate into a human-readable Chinese place name.
     */
    suspend fun resolve(context: Context, lat: Double, lng: Double): PlaceInfo? {
        if (!lat.isFinite() || !lng.isFinite()) return null
        getCached(context, lat, lng)?.let { return it }

        val appCtx = context.applicationContext
        val resolved = resolveWithAndroidGeocoder(appCtx, lat, lng)
            ?.takeIf { it.shortName.isNotBlank() }
            ?: resolveWithNominatim(lat, lng)?.takeIf { it.shortName.isNotBlank() }
            ?: return null

        saveToCache(appCtx, cacheKey(lat, lng), resolved)
        return resolved
    }

    /**
     * Forward-geocodes a free-text place query into WGS-84 candidate results.
     */
    suspend fun search(context: Context, query: String, limit: Int = 6): List<PlaceSearchResult> {
        val trimmed = query.trim()
        if (trimmed.isEmpty()) return emptyList()
        val safeLimit = limit.coerceIn(1, 10)

        val appCtx = context.applicationContext
        val fromGeocoder = searchWithAndroidGeocoder(appCtx, trimmed, safeLimit)
        if (fromGeocoder.isNotEmpty()) return fromGeocoder

        return searchWithNominatim(trimmed, safeLimit)
    }

    /**
     * Pure helper that builds clean, deduplicated pill-friendly short names and street addresses.
     */
    fun formatPlaceNames(
        admin: String?,
        city: String?,
        district: String?,
        road: String?,
        feature: String?
    ): PlaceInfo {
        val cAdmin = cleanToken(admin)
        val cCity = cleanToken(city)
        val cDistrict = cleanToken(district)
        val cRoad = cleanToken(road)
        val cFeature = cleanToken(feature)?.takeUnless { HOUSE_NUMBER_REGEX.matches(it) }

        val primaryCity = pickPrimaryCity(cAdmin, cCity)

        val baseArea = when {
            primaryCity != null && cDistrict != null -> {
                when {
                    primaryCity.equals(cDistrict, ignoreCase = true) ||
                        primaryCity.contains(cDistrict, ignoreCase = true) -> primaryCity
                    cDistrict.contains(primaryCity, ignoreCase = true) -> cDistrict
                    else -> joinSegments(primaryCity, cDistrict)
                }
            }
            primaryCity != null -> primaryCity
            cDistrict != null -> cDistrict
            else -> null
        }

        val shortName = buildConciseShortName(
            primaryCity = primaryCity,
            district = cDistrict,
            baseArea = baseArea,
            fallback = cRoad ?: cFeature
        )

        val streetPart = when {
            baseArea != null && cRoad != null -> {
                if (baseArea.contains(cRoad, ignoreCase = true)) {
                    baseArea
                } else {
                    joinSegments(baseArea, cRoad)
                }
            }
            baseArea != null -> baseArea
            cRoad != null -> cRoad
            else -> ""
        }

        val fullAddress = when {
            cFeature == null -> streetPart
            streetPart.isBlank() -> cFeature
            streetPart.contains(cFeature, ignoreCase = true) -> streetPart
            cRoad != null && cFeature.contains(cRoad, ignoreCase = true) && !cFeature.contains(baseArea ?: "", ignoreCase = true) -> {
                if (baseArea != null) joinSegments(baseArea, cFeature) else cFeature
            }
            cFeature.contains(streetPart, ignoreCase = true) -> cFeature
            else -> "$streetPart · $cFeature"
        }.ifBlank { shortName }

        return PlaceInfo(shortName = shortName, fullAddress = fullAddress)
    }

    /**
     * Pure JSON parser for OpenStreetMap Nominatim `/search` responses (offline unit-testable).
     */
    fun parseNominatimSearchJson(json: String): List<PlaceSearchResult> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val arr = jsonParser.parseToJsonElement(json) as? JsonArray ?: return emptyList()
            val seen = LinkedHashSet<String>()
            val out = ArrayList<PlaceSearchResult>(arr.size)
            for (elem in arr) {
                val obj = elem as? JsonObject ?: continue
                val lat = obj.str("lat")?.toDoubleOrNull() ?: continue
                val lng = obj.str("lon")?.toDoubleOrNull() ?: continue
                if (!lat.isFinite() || !lng.isFinite()) continue

                val topName = cleanToken(obj.str("name"))
                val displayName = obj.str("display_name").orEmpty()
                val displayParts = displayName.split(",").mapNotNull { cleanToken(it) }
                val addrObj = obj["address"] as? JsonObject

                val placeInfo = if (addrObj != null) {
                    parseNominatimAddress(addrObj, topName)
                } else {
                    PlaceInfo(
                        shortName = displayParts.drop(1).take(2).joinToString(" "),
                        fullAddress = displayParts.take(3).joinToString(" ")
                    )
                }

                val name = topName
                    ?: displayParts.firstOrNull()
                    ?: placeInfo.shortName.takeIf { it.isNotBlank() }
                    ?: continue

                val country = addrObj?.str("country")?.let { cleanToken(it) }
                val admin = addrObj?.str("state")?.let { cleanToken(it) }
                    ?: addrObj?.str("province")?.let { cleanToken(it) }

                val subtitle = when {
                    placeInfo.shortName.isNotBlank() && !placeInfo.shortName.equals(name, ignoreCase = true) ->
                        placeInfo.shortName
                    placeInfo.fullAddress.isNotBlank() && !placeInfo.fullAddress.equals(name, ignoreCase = true) ->
                        placeInfo.fullAddress
                    admin != null && !admin.equals(name, ignoreCase = true) -> admin
                    country != null && !country.equals(name, ignoreCase = true) -> country
                    displayParts.size > 1 -> displayParts.drop(1).take(2).joinToString(" · ")
                    else -> ""
                }

                val dedupKey = "${name.lowercase(Locale.ROOT)}|${(lat * 10_000.0).roundToLong()}|${(lng * 10_000.0).roundToLong()}"
                if (seen.add(dedupKey)) {
                    out += PlaceSearchResult(
                        name = name,
                        subtitle = subtitle,
                        lat = lat,
                        lng = lng
                    )
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    internal fun parseNominatimReverseJson(json: String): PlaceInfo? {
        if (json.isBlank()) return null
        return runCatching {
            val obj = jsonParser.parseToJsonElement(json).jsonObject
            val topName = cleanToken(obj.str("name"))
            val addrObj = obj["address"] as? JsonObject
            if (addrObj != null) {
                val info = parseNominatimAddress(addrObj, topName)
                if (info.shortName.isNotBlank()) return@runCatching info
                val country = cleanToken(addrObj.str("country"))
                if (country != null) return@runCatching PlaceInfo(country, country)
            }
            val displayParts = obj.str("display_name")
                ?.split(",")
                ?.mapNotNull { cleanToken(it) }
                .orEmpty()
            val fallback = topName ?: displayParts.firstOrNull() ?: return@runCatching null
            PlaceInfo(
                shortName = capShortName(fallback),
                fullAddress = displayParts.take(3).joinToString(" · ").ifBlank { fallback }
            )
        }.getOrNull()
    }

    private fun parseNominatimAddress(addrObj: JsonObject, topName: String?): PlaceInfo {
        val admin = addrObj.str("state") ?: addrObj.str("province") ?: addrObj.str("region")
        val city = addrObj.str("city")
            ?: addrObj.str("municipality")
            ?: addrObj.str("town")
            ?: addrObj.str("prefecture")
            ?: addrObj.str("county")
        val district = addrObj.str("city_district")
            ?: addrObj.str("district")
            ?: addrObj.str("borough")
            ?: addrObj.str("suburb")
            ?: addrObj.str("quarter")
            ?: if (addrObj.str("city") != null || addrObj.str("municipality") != null) addrObj.str("county") else null
        val road = addrObj.str("road")
            ?: addrObj.str("pedestrian")
            ?: addrObj.str("neighbourhood")
            ?: addrObj.str("residential")
        val feature = topName
            ?: addrObj.str("tourism")
            ?: addrObj.str("amenity")
            ?: addrObj.str("landmark")
            ?: addrObj.str("building")
            ?: addrObj.str("leisure")
            ?: addrObj.str("shop")
        return formatPlaceNames(
            admin = admin,
            city = city,
            district = district,
            road = road,
            feature = feature
        )
    }

    private suspend fun resolveWithAndroidGeocoder(
        context: Context,
        lat: Double,
        lng: Double
    ): PlaceInfo? {
        if (!runCatching { Geocoder.isPresent() }.getOrDefault(false)) return null
        val addr = withTimeoutOrNull(GEOCODER_REVERSE_TIMEOUT_MS) {
            runCatching {
                val geocoder = Geocoder(context, Locale.SIMPLIFIED_CHINESE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine<Address?> { cont ->
                        geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                            override fun onGeocode(addresses: MutableList<Address>) {
                                if (cont.isActive) cont.resume(addresses.firstOrNull())
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(null)
                            }
                        })
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        @Suppress("DEPRECATION")
                        geocoder.getFromLocation(lat, lng, 1)?.firstOrNull()
                    }
                }
            }.getOrNull()
        } ?: return null

        return addressToPlaceInfo(addr)
    }

    private suspend fun searchWithAndroidGeocoder(
        context: Context,
        query: String,
        limit: Int
    ): List<PlaceSearchResult> {
        if (!runCatching { Geocoder.isPresent() }.getOrDefault(false)) return emptyList()
        val addresses = withTimeoutOrNull(GEOCODER_SEARCH_TIMEOUT_MS) {
            runCatching {
                val geocoder = Geocoder(context, Locale.SIMPLIFIED_CHINESE)
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    suspendCancellableCoroutine<List<Address>> { cont ->
                        geocoder.getFromLocationName(query, limit, object : Geocoder.GeocodeListener {
                            override fun onGeocode(results: MutableList<Address>) {
                                if (cont.isActive) cont.resume(results)
                            }

                            override fun onError(errorMessage: String?) {
                                if (cont.isActive) cont.resume(emptyList())
                            }
                        })
                    }
                } else {
                    withContext(Dispatchers.IO) {
                        @Suppress("DEPRECATION")
                        geocoder.getFromLocationName(query, limit).orEmpty()
                    }
                }
            }.getOrDefault(emptyList())
        }.orEmpty()

        val seen = LinkedHashSet<String>()
        val results = ArrayList<PlaceSearchResult>(addresses.size)
        for (addr in addresses) {
            if (!addr.hasLatitude() || !addr.hasLongitude()) continue
            val lat = addr.latitude
            val lng = addr.longitude
            if (!lat.isFinite() || !lng.isFinite()) continue

            val info = addressToPlaceInfo(addr)
            val feature = cleanToken(addr.featureName)?.takeUnless {
                HOUSE_NUMBER_REGEX.matches(it) || it == addr.subThoroughfare
            }
            val road = cleanToken(addr.thoroughfare)
            val line0 = cleanToken(addr.getAddressLine(0))

            val name = feature
                ?: road
                ?: info?.shortName?.takeIf { it.isNotBlank() }
                ?: line0
                ?: continue

            val subtitle = when {
                info != null && info.shortName.isNotBlank() && !info.shortName.equals(name, ignoreCase = true) ->
                    info.shortName
                info != null && info.fullAddress.isNotBlank() && !info.fullAddress.equals(name, ignoreCase = true) ->
                    info.fullAddress
                line0 != null && !line0.equals(name, ignoreCase = true) -> line0
                else -> cleanToken(addr.countryName).orEmpty()
            }

            val dedupKey = "${name.lowercase(Locale.ROOT)}|${(lat * 10_000.0).roundToLong()}|${(lng * 10_000.0).roundToLong()}"
            if (seen.add(dedupKey)) {
                results += PlaceSearchResult(
                    name = name,
                    subtitle = subtitle,
                    lat = lat,
                    lng = lng
                )
            }
        }
        return results
    }

    private fun addressToPlaceInfo(addr: Address): PlaceInfo? {
        val city = addr.locality ?: addr.subAdminArea
        val district = addr.subLocality ?: if (addr.locality != null) addr.subAdminArea else null
        val rawFeature = addr.featureName?.takeUnless {
            it == addr.subThoroughfare || HOUSE_NUMBER_REGEX.matches(it.trim())
        }
        val formatted = formatPlaceNames(
            admin = addr.adminArea,
            city = city,
            district = district,
            road = addr.thoroughfare,
            feature = rawFeature
        )
        if (formatted.shortName.isNotBlank()) return formatted

        val fallbackLine = cleanToken(addr.getAddressLine(0))
            ?.removePrefix("中国")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: cleanToken(addr.countryName)
            ?: return null
        return PlaceInfo(shortName = capShortName(fallbackLine), fullAddress = fallbackLine)
    }

    private suspend fun resolveWithNominatim(lat: Double, lng: Double): PlaceInfo? =
        withContext(Dispatchers.IO) {
            runCatching {
                val urlStr = String.format(
                    Locale.US,
                    "https://nominatim.openstreetmap.org/reverse?format=json&lat=%.6f&lon=%.6f&zoom=16&accept-language=zh-CN",
                    lat,
                    lng
                )
                val body = httpGet(urlStr, NOMINATIM_REVERSE_TIMEOUT_MS) ?: return@runCatching null
                parseNominatimReverseJson(body)
            }.getOrNull()
        }

    private suspend fun searchWithNominatim(query: String, limit: Int): List<PlaceSearchResult> =
        withContext(Dispatchers.IO) {
            runCatching {
                val encoded = URLEncoder.encode(query, "UTF-8")
                val urlStr =
                    "https://nominatim.openstreetmap.org/search?format=json&addressdetails=1&accept-language=zh-CN&limit=$limit&q=$encoded"
                val body = httpGet(urlStr, NOMINATIM_SEARCH_TIMEOUT_MS) ?: return@runCatching emptyList()
                parseNominatimSearchJson(body)
            }.getOrDefault(emptyList())
        }

    private fun httpGet(urlStr: String, timeoutMs: Int): String? {
        val conn = (URL(urlStr).openConnection() as? HttpURLConnection) ?: return null
        return try {
            conn.requestMethod = "GET"
            conn.connectTimeout = timeoutMs
            conn.readTimeout = timeoutMs
            conn.setRequestProperty("User-Agent", USER_AGENT)
            conn.setRequestProperty("Accept", "application/json")
            conn.setRequestProperty("Accept-Language", "zh-CN,zh;q=0.9,en;q=0.5")
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
        } finally {
            conn.disconnect()
        }
    }

    private fun saveToCache(context: Context, key: String, info: PlaceInfo) {
        runCatching { memoryCache.put(key, info) }
        runCatching {
            val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            val editor = prefs.edit()
            if (prefs.all.size >= MAX_DISK_ENTRIES) {
                editor.clear()
            }
            editor.putString(key, "${info.shortName}$CACHE_SEP${info.fullAddress}")
            editor.apply()
        }
    }

    private fun deserializeCacheValue(raw: String): PlaceInfo? {
        val idx = raw.indexOf(CACHE_SEP)
        if (idx <= 0) return null
        val shortName = raw.substring(0, idx).trim()
        val fullAddress = raw.substring(idx + 1).trim().ifBlank { shortName }
        if (shortName.isBlank()) return null
        return PlaceInfo(shortName = shortName, fullAddress = fullAddress)
    }

    private fun cleanToken(raw: String?): String? {
        val trimmed = raw?.trim().orEmpty()
        if (trimmed.isEmpty()) return null
        val withoutLeadingPlus = trimmed.replace(LEADING_PLUS_CODE_REGEX, "").trim()
        if (withoutLeadingPlus.isEmpty()) return null
        if (PLUS_CODE_REGEX.matches(withoutLeadingPlus)) return null
        if (PURE_NUMBER_OR_PUNCT_REGEX.matches(withoutLeadingPlus)) return null
        if (COORD_STRING_REGEX.matches(withoutLeadingPlus)) return null
        return withoutLeadingPlus
    }

    private fun pickPrimaryCity(admin: String?, city: String?): String? {
        if (city == null) return admin
        if (admin == null) return city
        return when {
            city.equals(admin, ignoreCase = true) -> city
            city.contains(admin, ignoreCase = true) -> city
            admin.contains(city, ignoreCase = true) && admin.endsWith("市") -> admin
            else -> city
        }
    }

    private fun buildConciseShortName(
        primaryCity: String?,
        district: String?,
        baseArea: String?,
        fallback: String?
    ): String {
        val candidate = baseArea ?: fallback ?: return ""
        val isLatin = ASCII_LATIN_REGEX.containsMatchIn(candidate)
        if (!isLatin) {
            if (candidate.length <= 10) return candidate
            if (primaryCity != null && primaryCity.length <= 10) return primaryCity
            if (district != null && district.length <= 10) return district
            return candidate.take(10)
        }
        if (candidate.length <= 14) return candidate
        if (primaryCity != null && primaryCity.length <= 16) return primaryCity
        return candidate.take(15) + "…"
    }

    private fun capShortName(raw: String): String {
        val isLatin = ASCII_LATIN_REGEX.containsMatchIn(raw)
        val limit = if (isLatin) 16 else 10
        return if (raw.length <= limit) raw else raw.take(limit)
    }

    private fun joinSegments(first: String, second: String): String {
        val isLatin = ASCII_LATIN_REGEX.containsMatchIn(first) || ASCII_LATIN_REGEX.containsMatchIn(second)
        return if (isLatin) "$first, $second" else "$first$second"
    }

    private fun JsonObject.str(key: String): String? =
        this[key]?.jsonPrimitive?.contentOrNull?.takeIf { it.isNotBlank() }
}
