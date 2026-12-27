package it.atacmerda.app.data

/**
 * Read-only view of the transit network consumed by the UI, the planner and the engine.
 * Implemented by the real GTFS snapshot network.
 */
interface TransitNetwork {
    val lines: List<TransitLine>
    val stops: List<TransitStop>
    val linesById: Map<String, TransitLine>
    val stopsById: Map<String, TransitStop>
    val defaultPosition: LatLng
    val landmarks: List<Place>
    val stopPlaces: List<Place>
    val allPlaces: List<Place>
    fun searchPlaces(query: String, limit: Int = 30): List<Place>
    fun defaultPlace(id: String): Place?
}
