package it.atacmerda.app.data

import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

data class NearbyStop(
    val stop: TransitStop,
    val distanceMeters: Int,
    val nextArrivals: List<Arrival>,
)

/**
 * Deterministic demo engine. Every line runs with periodic service all day long, so the demo
 * is always populated regardless of the device clock. GPS vehicles, estimated delays and
 * scheduled-only trips are all derived from the same pseudo-random seed.
 */
class DemoTransitEngine(
    override val network: TransitNetwork = DemoNetwork,
    private val zoneId: ZoneId = ZoneId.systemDefault(),
) : TransitEngine {
    private enum class Tracking { GPS, ESTIMATED, NONE }

    private data class TripState(
        val k: Long,
        val tracking: Tracking,
        val delaySeconds: Int,
        val scheduledDeparture: Double,
        val actualDeparture: Double,
        val active: Boolean,
    )

    private val footpaths: Map<String, List<Pair<String, Int>>> by lazy {
        buildFootpaths(network.stops, maxMeters = 300.0)
    }

    private val planner: JourneyPlanner by lazy { JourneyPlanner(network, footpaths) }

    /** Seconds since local midnight, including milliseconds. */
    fun serviceSeconds(nowMs: Long): Double {
        val time = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalTime()
        return time.toSecondOfDay().toDouble() + time.nano / 1_000_000_000.0
    }

    // ------------------------------------------------------------------ trips & vehicles

    private fun mix(value: Long): Long {
        var z = value + -0x61c8864680b583ebL
        z = (z xor (z ushr 30)) * -0x40a7b892e31b1a47L
        z = (z xor (z ushr 27)) * -0x6b2fb644ecceee15L
        return z xor (z ushr 31)
    }

    private fun tripHash(lineId: String, directionIndex: Int, k: Long, salt: Long): Long {
        var h = lineId.fold(1125899906842597L) { acc, c -> 31 * acc + c.code }
        h = mix(h xor (directionIndex * 0x9E3779B9L) xor (k * -0x40A7B892E31B1A47L) xor salt)
        return h
    }

    private fun delayFor(lineId: String, directionIndex: Int, k: Long, tracking: Tracking): Int {
        if (tracking == Tracking.NONE) return 0
        val h = tripHash(lineId, directionIndex, k, 11L)
        val bucket = (((h ushr 7) and 0x7FFFFFFF) % 10).toInt()
        return when (bucket) {
            0, 1, 2 -> 0
            3, 4, 5 -> 30 + ((h ushr 17).toInt() and 0x3F) % 46
            6, 7 -> 75 + ((h ushr 21).toInt() and 0x7F) % 50
            else -> 120 + ((h ushr 25).toInt() and 0x7F) % 81
        }
    }

    private fun trackingFor(lineId: String, directionIndex: Int, k: Long): Tracking {
        val h = tripHash(lineId, directionIndex, k, 23L)
        val r = ((h ushr 5) and 0x7FFFFFFF) % 10
        return when {
            r < 6 -> Tracking.GPS
            r < 8 -> Tracking.ESTIMATED
            else -> Tracking.NONE
        }
    }

    private fun tripState(line: TransitLine, directionIndex: Int, direction: LineDirection, k: Long, t: Double): TripState {
        val tracking = trackingFor(line.id, directionIndex, k)
        val delay = delayFor(line.id, directionIndex, k, tracking)
        val scheduled = direction.offsetSeconds + k * direction.headwaySeconds.toDouble()
        // A tracked trip only becomes "live" once the vehicle has actually left the terminal.
        val actual = scheduled + delay
        val active = tracking == Tracking.GPS && t >= actual && t <= actual + direction.totalSeconds + 20.0
        return TripState(k, tracking, delay, scheduled, actual, active)
    }

    override fun vehiclesForLine(lineId: String, directionIndex: Int, nowMs: Long): List<VehicleOnMap> {
        val line = network.linesById[lineId] ?: return emptyList()
        val direction = line.directions.getOrNull(directionIndex) ?: return emptyList()
        val t = serviceSeconds(nowMs)
        val kMin = floor((t - direction.totalSeconds - 360.0 - direction.offsetSeconds) / direction.headwaySeconds).toLong() - 1
        val kMax = floor((t - direction.offsetSeconds) / direction.headwaySeconds).toLong() + 1
        val result = ArrayList<VehicleOnMap>()
        var k = kMin
        while (k <= kMax) {
            val state = tripState(line, directionIndex, direction, k, t)
            if (state.active) {
                val elapsed = t - state.actualDeparture
                val totalMeters = direction.shapeCumulativeMeters.last()
                val (distance, nextStopName, etaNext) = if (elapsed >= direction.totalSeconds) {
                    Triple(totalMeters, "Capolinea", 0)
                } else {
                    var idx = 0
                    while (idx < direction.stops.lastIndex && direction.stopCumulativeSeconds[idx + 1] <= elapsed) idx++
                    val t0 = direction.stopCumulativeSeconds[idx].toDouble()
                    val t1 = direction.stopCumulativeSeconds[idx + 1].toDouble()
                    val frac = ((elapsed - t0) / (t1 - t0)).coerceIn(0.0, 1.0)
                    val m0 = direction.stopCumulativeMeters[idx]
                    val m1 = direction.stopCumulativeMeters[idx + 1]
                    Triple(
                        m0 + (m1 - m0) * frac,
                        direction.stops[idx + 1].name,
                        ceil(t1 - elapsed).toInt().coerceAtLeast(0),
                    )
                }
                val position = Geo.pointAtDistance(direction.shape, direction.shapeCumulativeMeters, distance)
                val ahead = Geo.pointAtDistance(direction.shape, direction.shapeCumulativeMeters, (distance + 25.0).coerceAtMost(totalMeters))
                val behind = Geo.pointAtDistance(direction.shape, direction.shapeCumulativeMeters, (distance - 25.0).coerceAtLeast(0.0))
                val bearing = if (ahead.lat != behind.lat || ahead.lon != behind.lon) Geo.bearingDegrees(behind, ahead) else 0f
                result += VehicleOnMap(
                    id = vehicleId(line.id, directionIndex, k),
                    lineId = line.id,
                    lineCode = line.code,
                    lineColor = line.color,
                    directionIndex = directionIndex,
                    headsign = direction.headsign,
                    position = position,
                    bearing = bearing,
                    progress = (distance / totalMeters).toFloat(),
                    nextStopName = nextStopName,
                    etaNextStopSeconds = etaNext,
                    delaySeconds = state.delaySeconds,
                )
            }
            k++
        }
        return result.sortedBy { it.progress }
    }

    override fun activeVehicleCount(lineId: String, nowMs: Long): Int =
        (0..1).sumOf { vehiclesForLine(lineId, it, nowMs).size }

    private fun vehicleId(lineId: String, directionIndex: Int, k: Long): String = "$lineId:$directionIndex:$k"

    // ------------------------------------------------------------------ arrivals

    override fun arrivalsAt(
        stopId: String,
        nowMs: Long,
        perLineDirection: Int,
        horizonSeconds: Int,
        lineFilter: Set<String>?,
    ): List<Arrival> {
        val stop = network.stopsById[stopId] ?: return emptyList()
        val t = serviceSeconds(nowMs)
        val result = ArrayList<Arrival>()
        for (line in network.lines) {
            if (line.id !in stop.lineIds) continue
            if (lineFilter != null && line.id !in lineFilter) continue
            line.directions.forEachIndexed { dirIndex, direction ->
                val stopIndex = direction.stops.indexOfFirst { it.stopId == stopId }
                // At a terminus we only show departing trips (from the opposite direction).
                if (stopIndex < 0 || stopIndex >= direction.stops.lastIndex) return@forEachIndexed
                val stopTime = direction.stopCumulativeSeconds[stopIndex].toDouble()
                val baseK = floor((t - stopTime - direction.offsetSeconds) / direction.headwaySeconds).toLong() - 2
                val maxK = baseK + (horizonSeconds / direction.headwaySeconds) + 5
                val collected = ArrayList<Arrival>()
                var k = baseK
                while (k <= maxK) {
                    val state = tripState(line, dirIndex, direction, k, t)
                    val scheduledAtStop = state.scheduledDeparture + stopTime
                    val (status, actualAtStop, updatedAgo, delay) = when {
                        state.active -> {
                            val actual = scheduledAtStop + state.delaySeconds
                            val fresh = 2 + (tripHash(line.id, dirIndex, k, 31L) ushr 8).mod(7L).toInt()
                            ArrivalState(ArrivalStatus.GPS, actual, fresh, state.delaySeconds)
                        }
                        state.tracking == Tracking.ESTIMATED -> {
                            val fresh = 15 + (tripHash(line.id, dirIndex, k, 37L) ushr 8).mod(26L).toInt()
                            ArrivalState(ArrivalStatus.ESTIMATED, scheduledAtStop + state.delaySeconds, fresh, state.delaySeconds)
                        }
                        else -> ArrivalState(ArrivalStatus.SCHEDULED, scheduledAtStop, 0, 0)
                    }
                    val eta = actualAtStop - t
                    if (eta >= -8.0 && eta <= horizonSeconds && collected.size < perLineDirection) {
                        val key = state.k
                        collected += Arrival(
                            id = "${line.id}:$dirIndex:$key:$stopId",
                            lineId = line.id,
                            lineCode = line.code,
                            lineName = line.name,
                            mode = line.mode,
                            lineColor = line.color,
                            headsign = direction.headsign,
                            stopId = stopId,
                            stopName = stop.name,
                            directionIndex = dirIndex,
                            etaSeconds = eta.coerceAtLeast(0.0).roundToInt(),
                            status = status,
                            updatedAgoSeconds = updatedAgo,
                            delaySeconds = delay,
                            vehicleId = if (status == ArrivalStatus.GPS) vehicleId(line.id, dirIndex, key) else null,
                        )
                    }
                    k++
                }
                result += collected.sortedBy { it.etaSeconds }
            }
        }
        // Re-number after per-direction truncation, then sort globally.
        return result.sortedWith(compareBy<Arrival> { it.etaSeconds }.thenBy { it.lineCode }.thenBy { it.headsign })
            .take(60)
    }

    private data class ArrivalState(
        val status: ArrivalStatus,
        val actualAtStop: Double,
        val updatedAgo: Int,
        val delay: Int,
    )

    override fun nearbyStops(position: LatLng, nowMs: Long, limit: Int, radiusMeters: Double): List<NearbyStop> {
        return network.stops.asSequence()
            .map { it to Geo.distanceMeters(position, it.position) }
            .filter { it.second <= radiusMeters }
            .sortedBy { it.second }
            .take(limit)
            .map { (stop, distance) ->
                NearbyStop(
                    stop = stop,
                    distanceMeters = distance.roundToInt(),
                    nextArrivals = arrivalsAt(stop.id, nowMs, perLineDirection = 1, horizonSeconds = 1800).take(3),
                )
            }
            .toList()
    }

    // ------------------------------------------------------------------ journey planning

    override fun planJourneys(
        origin: Place,
        destination: Place,
        nowMs: Long,
        departureOffsetSeconds: Int,
        maxResults: Int,
    ): List<Journey> = planner.plan(
        origin = origin,
        destination = destination,
        nowMs = nowMs,
        t0 = serviceSeconds(nowMs) + departureOffsetSeconds,
        departureOffsetSeconds = departureOffsetSeconds,
        maxResults = maxResults,
    )
}
