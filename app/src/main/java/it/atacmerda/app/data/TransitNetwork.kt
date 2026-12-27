package it.atacmerda.app.data

/**
 * Read-only view of a transit network consumed by the UI, the planner and the engines.
 * Implemented by the curated demo network and by the real GTFS snapshot network.
 */
interface TransitNetwork {
    val lines: List<TransitLine>
    val stops: List<TransitStop>
    val linesById: Map<String, TransitLine>
    val stopsById: Map<String, TransitStop>
    val demoPosition: LatLng
    val landmarks: List<Place>
    val stopPlaces: List<Place>
    val allPlaces: List<Place>
    val isDemo: Boolean

    /** Label shown in the small chip next to screen titles. */
    val chipLabel: String get() = if (isDemo) "DEMO" else "LIVE"

    fun searchPlaces(query: String, limit: Int = 30): List<Place>
    fun defaultPlace(id: String): Place?
}
