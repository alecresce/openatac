package it.atacmerda.app.data

import androidx.compose.runtime.Immutable

@Immutable
data class LatLng(val lat: Double, val lon: Double)

enum class TransitMode(val label: String, val color: Long, val onColor: Long) {
    // One colour per macro-category: underground (metro) vs surface (bus and tram).
    METRO("Metro", 0xFFC92A2A, 0xFFFFFFFF),
    BUS("Bus", 0xFF1864AB, 0xFFFFFFFF),
    TRAM("Tram", 0xFF1864AB, 0xFFFFFFFF),
}

enum class ArrivalStatus(val label: String) {
    GPS("GPS"),
    ESTIMATED("Stimato"),
    SCHEDULED("Programmato"),
}

@Immutable
data class TransitStop(
    val id: String,
    val name: String,
    val position: LatLng,
    val lineIds: List<String>,
)

@Immutable
data class StopOnLine(
    val stopId: String,
    val name: String,
    val position: LatLng,
)

@Immutable
data class LineDirection(
    val id: String,
    val headsign: String,
    val stops: List<StopOnLine>,
    val shape: List<LatLng>,
    val shapeCumulativeMeters: DoubleArray,
    val stopCumulativeMeters: DoubleArray,
    /** Seconds from the departure at the first stop to each stop. */
    val stopCumulativeSeconds: IntArray,
    val totalSeconds: Int,
    val headwaySeconds: Int,
    val offsetSeconds: Int,
    /** Optional service window (seconds since midnight, can exceed 86400). 0 = unrestricted. */
    val serviceStartSeconds: Int = 0,
    val serviceEndSeconds: Int = 0,
    /** GTFS direction_id (0/1) this direction was built from; lines may lack one of the two. */
    val gtfsDirectionId: Int = 0,
)

@Immutable
data class TransitLine(
    val id: String,
    val code: String,
    val name: String,
    val mode: TransitMode,
    val color: Long,
    val onColor: Long,
    val directions: List<LineDirection>,
) {
    val colorHex: String
        get() = String.format("#%06X", color and 0xFFFFFF)

    /** "Capolinea A ↔ Capolinea B" summary that also works for lines with a single direction. */
    val headsignSummary: String
        get() = directions.map { it.headsign }.distinct().joinToString(" ↔ ")
}

@Immutable
data class Arrival(
    val id: String,
    val lineId: String,
    val lineCode: String,
    val lineName: String,
    val mode: TransitMode,
    val lineColor: Long,
    val headsign: String,
    val stopId: String,
    val stopName: String,
    val directionIndex: Int,
    val etaSeconds: Int,
    val status: ArrivalStatus,
    val updatedAgoSeconds: Int,
    val delaySeconds: Int,
    val vehicleId: String?,
)

@Immutable
data class VehicleOnMap(
    val id: String,
    val lineId: String,
    val lineCode: String,
    val lineColor: Long,
    val directionIndex: Int,
    val headsign: String,
    val position: LatLng,
    val bearing: Float,
    val progress: Float,
    val nextStopName: String,
    val etaNextStopSeconds: Int,
    val delaySeconds: Int,
)

@Immutable
data class NearbyStop(
    val stop: TransitStop,
    val distanceMeters: Int,
    val nextArrivals: List<Arrival>,
)

enum class PlaceKind(val label: String) {
    LANDMARK("Luogo"),
    STOP("Fermata"),
    ADDRESS("Indirizzo"),
    CURRENT("Posizione"),
}

@Immutable
data class Place(
    val id: String,
    val name: String,
    val subtitle: String,
    val position: LatLng,
    val kind: PlaceKind,
    val stopId: String? = null,
)

enum class LegType { WALK, TRANSIT }

@Immutable
data class JourneyLeg(
    val type: LegType,
    val fromName: String,
    val toName: String,
    val departMs: Long,
    val arriveMs: Long,
    val lineId: String? = null,
    val lineCode: String? = null,
    val lineName: String? = null,
    val lineColor: Long? = null,
    val mode: TransitMode? = null,
    val headsign: String? = null,
    val stops: List<StopOnLine> = emptyList(),
    val stopIndexes: List<Int> = emptyList(),
    val walkMeters: Int = 0,
    val instruction: String = "",
)

@Immutable
data class Journey(
    val id: String,
    val origin: Place,
    val destination: Place,
    val legs: List<JourneyLeg>,
    val departMs: Long,
    val arriveMs: Long,
    val walkMeters: Int,
    val walkSeconds: Int,
    val transfers: Int,
) {
    val durationSeconds: Int get() = ((arriveMs - departMs) / 1000L).toInt()
}
