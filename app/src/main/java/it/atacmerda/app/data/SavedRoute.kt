package it.atacmerda.app.data

import androidx.compose.runtime.Immutable
import org.json.JSONArray
import org.json.JSONObject

@Immutable
data class SavedRouteLine(val code: String, val color: Long)

/** A planner route saved by the user: endpoints plus the transit lines used as a quick preview. */
@Immutable
data class SavedRoute(
    val id: String,
    val origin: Place,
    val destination: Place,
    val lines: List<SavedRouteLine> = emptyList(),
    val walkMeters: Int = 0,
    val savedAtMs: Long = 0L,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("origin", origin.toJson())
        put("destination", destination.toJson())
        put("walkMeters", walkMeters)
        put("savedAtMs", savedAtMs)
        put("lines", JSONArray().apply {
            lines.forEach { line ->
                put(JSONObject().put("code", line.code).put("color", line.color))
            }
        })
    }

    companion object {
        fun idFor(journey: Journey): String = buildString {
            append(journey.origin.id)
            append('>')
            append(journey.destination.id)
            journey.legs.filter { it.type == LegType.TRANSIT }.forEach { leg ->
                append('|')
                append(leg.lineId.orEmpty())
                append(':')
                append(leg.stops.firstOrNull()?.stopId.orEmpty())
                append('>')
                append(leg.stops.lastOrNull()?.stopId.orEmpty())
            }
        }

        fun fromJourney(journey: Journey, savedAtMs: Long = System.currentTimeMillis()): SavedRoute =
            SavedRoute(
                id = idFor(journey),
                origin = journey.origin,
                destination = journey.destination,
                lines = journey.legs.filter { it.type == LegType.TRANSIT }.mapNotNull { leg ->
                    val code = leg.lineCode ?: return@mapNotNull null
                    SavedRouteLine(code, leg.lineColor ?: 0xFFD9480F)
                },
                walkMeters = journey.walkMeters,
                savedAtMs = savedAtMs,
            )

        fun fromJson(o: JSONObject): SavedRoute? = runCatching {
            val origin = parsePlace(o.getJSONObject("origin")) ?: return null
            val destination = parsePlace(o.getJSONObject("destination")) ?: return null
            val linesJson = o.optJSONArray("lines") ?: JSONArray()
            val lines = ArrayList<SavedRouteLine>(linesJson.length())
            for (i in 0 until linesJson.length()) {
                val lo = linesJson.getJSONObject(i)
                val code = lo.optString("code")
                if (code.isNotBlank()) lines += SavedRouteLine(code, lo.optLong("color", 0xFFD9480F))
            }
            SavedRoute(
                id = o.optString("id").ifBlank { "${origin.id}>${destination.id}" },
                origin = origin,
                destination = destination,
                lines = lines,
                walkMeters = o.optInt("walkMeters", 0),
                savedAtMs = o.optLong("savedAtMs", 0L),
            )
        }.getOrNull()

        fun listToJson(routes: List<SavedRoute>): String =
            JSONArray().apply { routes.forEach { put(it.toJson()) } }.toString()

        fun listFromJson(text: String): List<SavedRoute> = runCatching {
            val arr = JSONArray(text)
            (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.let { fromJson(it) } }
        }.getOrDefault(emptyList())

        private fun Place.toJson(): JSONObject = JSONObject().apply {
            put("id", id)
            put("name", name)
            put("subtitle", subtitle)
            put("lat", position.lat)
            put("lon", position.lon)
            put("kind", kind.name)
            if (stopId != null) put("stopId", stopId)
        }

        private fun parsePlace(o: JSONObject): Place? = runCatching {
            val id = o.optString("id")
            val name = o.optString("name")
            if (id.isBlank() || name.isBlank()) return null
            Place(
                id = id,
                name = name,
                subtitle = o.optString("subtitle"),
                position = LatLng(o.getDouble("lat"), o.getDouble("lon")),
                kind = runCatching { PlaceKind.valueOf(o.optString("kind", PlaceKind.LANDMARK.name)) }
                    .getOrDefault(PlaceKind.LANDMARK),
                stopId = o.optString("stopId").takeIf { it.isNotBlank() && it != "null" },
            )
        }.getOrNull()
    }
}
