package it.atacmerda.app.data

import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Free OpenStreetMap geocoding through Nominatim (no API key). Used by the planner picker to
 * find streets, squares and addresses outside the transit catalog.
 * Usage policy: identifying User-Agent and at most one request per second.
 */
class GeocodingRepository(private val userAgent: String) {
    @Volatile private var lastRequestAtMs = 0L

    fun search(query: String, limit: Int = 8): List<Place> {
        val q = query.trim()
        if (q.length < 2) return emptyList()
        val encoded = URLEncoder.encode(q, "UTF-8")
        val url = "https://nominatim.openstreetmap.org/search?format=jsonv2&addressdetails=1" +
            "&limit=$limit&accept-language=it&countrycodes=it" +
            "&viewbox=12.30,42.10,12.75,41.70&bounded=1&q=$encoded"
        val body = request(url) ?: return emptyList()
        return parseSearchResponse(body)
    }

    fun reverse(position: LatLng): Place? {
        val url = "https://nominatim.openstreetmap.org/reverse?format=jsonv2&addressdetails=1" +
            "&zoom=18&accept-language=it&lat=${position.lat}&lon=${position.lon}"
        val body = request(url) ?: return null
        return parseReverseResponse(body, position)
    }

    private fun request(url: String): String? {
        val now = System.currentTimeMillis()
        val waitMs = synchronized(this) {
            val wait = 1000L - (now - lastRequestAtMs)
            if (wait > 0) wait else 0L
        }
        if (waitMs > 0) Thread.sleep(waitMs)
        synchronized(this) { lastRequestAtMs = System.currentTimeMillis() }
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8_000
            readTimeout = 12_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Accept-Language", "it")
            instanceFollowRedirects = true
        }
        return try {
            if (conn.responseCode !in 200..299) return null
            conn.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        } finally {
            conn.disconnect()
        }
    }

    companion object {
        private const val ROME_LAT_MIN = 41.55
        private const val ROME_LAT_MAX = 42.25
        private const val ROME_LON_MIN = 12.10
        private const val ROME_LON_MAX = 12.95

        fun parseSearchResponse(body: String): List<Place> {
            val arr = runCatching { JSONArray(body) }.getOrNull() ?: return emptyList()
            val out = ArrayList<Place>(arr.length())
            val seen = HashSet<String>()
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                val lat = o.optString("lat").toDoubleOrNull() ?: continue
                val lon = o.optString("lon").toDoubleOrNull() ?: continue
                if (lat !in ROME_LAT_MIN..ROME_LAT_MAX || lon !in ROME_LON_MIN..ROME_LON_MAX) continue
                val display = o.optString("display_name").trim()
                val address = o.optJSONObject("address")
                val road = address?.optString("road").orEmpty().trim()
                val houseNumber = address?.optString("house_number").orEmpty().trim()
                val rawName = o.optString("name").trim()
                val name = when {
                    rawName.isNotBlank() -> rawName
                    road.isNotBlank() -> listOf(road, houseNumber).filter { it.isNotBlank() }.joinToString(" ")
                    display.isNotBlank() -> display.substringBefore(",").trim()
                    else -> continue
                }
                val locality = listOf(
                    "suburb", "neighbourhood", "quarter", "borough", "city_district", "municipality", "city", "town",
                ).firstNotNullOfOrNull { key ->
                    address?.optString(key)?.trim()?.takeIf { it.isNotBlank() }
                }
                val subtitleParts = ArrayList<String>()
                if (road.isNotBlank() && !name.contains(road, ignoreCase = true)) {
                    subtitleParts += listOf(road, houseNumber).filter { it.isNotBlank() }.joinToString(" ")
                }
                if (locality != null && !name.contains(locality, ignoreCase = true)) subtitleParts += locality
                if (subtitleParts.isEmpty() && display.isNotBlank()) {
                    subtitleParts += display.split(",").drop(1).take(2).joinToString(",") { it.trim() }.trim()
                }
                val id = "osm:" + (o.optString("osm_type").ifBlank { "p" }) + "/" + (o.optString("osm_id").ifBlank { "${lat}_$lon" })
                val subtitle = subtitleParts.filter { it.isNotBlank() }.joinToString(" · ").ifBlank { "Roma" }
                // A long street is returned once per OSM way with the same label: keep just one.
                if (!seen.add(id) || !seen.add("${name.lowercase()}|${subtitle.lowercase()}")) continue
                out += Place(
                    id = id,
                    name = name,
                    subtitle = subtitle,
                    position = LatLng(lat, lon),
                    kind = PlaceKind.ADDRESS,
                )
            }
            return out
        }

        fun parseReverseResponse(body: String, position: LatLng): Place? {
            val o = runCatching { JSONObject(body) }.getOrNull() ?: return null
            if (o.has("error")) return null
            val display = o.optString("display_name").trim()
            val address = o.optJSONObject("address")
            val road = address?.optString("road").orEmpty().trim()
            val houseNumber = address?.optString("house_number").orEmpty().trim()
            val name = when {
                road.isNotBlank() -> listOf(road, houseNumber).filter { it.isNotBlank() }.joinToString(" ")
                o.optString("name").isNotBlank() -> o.optString("name").trim()
                display.isNotBlank() -> display.substringBefore(",").trim()
                else -> "Posizione corrente"
            }
            val locality = listOf("suburb", "neighbourhood", "city", "town", "municipality")
                .firstNotNullOfOrNull { key -> address?.optString(key)?.trim()?.takeIf { it.isNotBlank() } }
            val subtitle = buildString {
                append("Posizione corrente")
                if (locality != null && !name.contains(locality, ignoreCase = true)) append(" · ").append(locality)
            }
            return Place(
                id = "current:${"%.5f".format(position.lat)},${"%.5f".format(position.lon)}",
                name = name,
                subtitle = subtitle,
                position = position,
                kind = PlaceKind.CURRENT,
            )
        }
    }
}
