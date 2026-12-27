package it.atacmerda.app.data

/** Engine contract used by the ViewModel and screens. */
interface TransitEngine {
    val network: TransitNetwork

    fun arrivalsAt(
        stopId: String,
        nowMs: Long,
        perLineDirection: Int = 4,
        horizonSeconds: Int = 3600,
        lineFilter: Set<String>? = null,
    ): List<Arrival>

    fun nearbyStops(
        position: LatLng,
        nowMs: Long,
        limit: Int = 10,
        radiusMeters: Double = 1100.0,
    ): List<NearbyStop>

    fun vehiclesForLine(lineId: String, directionIndex: Int, nowMs: Long): List<VehicleOnMap>

    fun activeVehicleCount(lineId: String, nowMs: Long): Int

    fun planJourneys(
        origin: Place,
        destination: Place,
        nowMs: Long,
        departureOffsetSeconds: Int = 0,
        maxResults: Int = 4,
    ): List<Journey>
}
