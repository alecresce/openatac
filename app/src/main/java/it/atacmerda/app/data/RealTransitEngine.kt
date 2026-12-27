package it.atacmerda.app.data

import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Engine backed by the real GTFS snapshot network + live GTFS-Realtime feeds.
 *
 * Real-time arrivals come from TripUpdates stop_time_update entries (GPS when the trip
 * also has a fresh VehiclePosition, Stimato otherwise). Routes/directions without live
 * predictions fall back to the static timetable summary and are marked Programmato.
 */
class RealTransitEngine(override val network: RealNetwork) : TransitEngine {
    private val zoneId: ZoneId = ZoneId.of("Europe/Rome")

    private val planner: JourneyPlanner by lazy {
        JourneyPlanner(network, buildFootpaths(network.stops, 300.0))
    }

    private data class RtPrediction(
        val tripId: String,
        val routeId: String,
        val directionId: Int,
        val stopId: String,
        val timeMs: Long,
        val vehicleId: String?,
        val delaySeconds: Int,
        val hasGps: Boolean,
        val updatedAgoSeconds: Int,
    )

    @Volatile private var fetchedAtMs: Long = 0L
    @Volatile private var predictionsByStop: Map<String, List<RtPrediction>> = emptyMap()
    @Volatile private var vehiclesByRouteDir: Map<String, List<RtVehicle>> = emptyMap()
    @Volatile private var vehiclesByRoute: Map<String, List<RtVehicle>> = emptyMap()
    @Volatile private var tripDelayByTrip: Map<String, Int> = emptyMap()
    @Volatile private var hasRealtime: Boolean = false

    val lastUpdateMs: Long get() = fetchedAtMs
    val realtimeActive: Boolean get() = hasRealtime

    fun updateRealtime(snapshot: RtSnapshot) {
        val receivedAt = System.currentTimeMillis()
        val feedAt = snapshot.fetchedAtMs.takeIf { it in (receivedAt - 5 * 60_000L)..(receivedAt + 60_000L) } ?: receivedAt
        val vehicles = snapshot.vehicles.filter { it.routeId != null }
        val byRouteDir = HashMap<String, MutableList<RtVehicle>>()
        val byRoute = HashMap<String, MutableList<RtVehicle>>()
        val byTrip = HashMap<String, RtVehicle>()
        val byVehicleId = HashMap<String, RtVehicle>()
        vehicles.forEach { v ->
            val route = v.routeId ?: return@forEach
            byRouteDir.getOrPut("$route|${v.directionId}") { ArrayList() }.add(v)
            byRoute.getOrPut(route) { ArrayList() }.add(v)
            v.tripId?.let { byTrip[it] = v }
            v.vehicleId?.let { byVehicleId[it] = v }
        }

        val predictions = HashMap<String, MutableList<RtPrediction>>()
        val delays = HashMap<String, Int>()
        snapshot.tripUpdates.forEach { tu ->
            val route = tu.routeId ?: return@forEach
            val tripId = tu.tripId.orEmpty()
            val vehicle = byTrip[tripId] ?: tu.vehicleId?.let { byVehicleId[it] }
            val vehicleFresh = vehicle != null &&
                (vehicle.timestampSec <= 0L || receivedAt / 1000L - vehicle.timestampSec <= 240L)
            tu.delaySec?.let { delays[tripId] = it }
            tu.stopUpdates.forEach { stu ->
                val stopId = stu.stopId ?: return@forEach
                if (stu.scheduleRelationship == 1 || stu.scheduleRelationship == 2) return@forEach
                val timeSec = stu.departureSec ?: stu.arrivalSec ?: return@forEach
                val delay = stu.delaySec ?: tu.delaySec ?: 0
                if (stu.delaySec == null && tu.delaySec != null) delays.putIfAbsent(tripId, delay)
                val updatedAgo = ((receivedAt - feedAt) / 1000L).coerceAtLeast(0L).toInt()
                predictions.getOrPut(stopId) { ArrayList() }.add(
                    RtPrediction(
                        tripId = tripId,
                        routeId = route,
                        directionId = tu.directionId,
                        stopId = stopId,
                        timeMs = timeSec * 1000L,
                        vehicleId = (vehicle ?: tu.vehicleId?.let { byVehicleId[it] })?.vehicleId ?: tu.vehicleId,
                        delaySeconds = delay,
                        hasGps = vehicleFresh,
                        updatedAgoSeconds = updatedAgo,
                    ),
                )
            }
        }

        vehiclesByRouteDir = byRouteDir.mapValues { it.value.sortedBy { v -> v.timestampSec } }
        vehiclesByRoute = byRoute
        tripDelayByTrip = delays
        predictionsByStop = predictions
        fetchedAtMs = feedAt
        hasRealtime = snapshot.vehicles.isNotEmpty() || snapshot.tripUpdates.isNotEmpty()
    }

    /** Seconds since local midnight; late-night trips after 04:00 wrap into 24:00+. */
    private fun serviceSeconds(nowMs: Long): Double {
        val time = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalTime()
        var seconds = time.toSecondOfDay().toDouble() + time.nano / 1_000_000_000.0
        if (seconds < 4 * 3600) seconds += 86400.0
        return seconds
    }

    override fun arrivalsAt(
        stopId: String,
        nowMs: Long,
        perLineDirection: Int,
        horizonSeconds: Int,
        lineFilter: Set<String>?,
    ): List<Arrival> {
        val stop = network.stopsById[stopId] ?: return emptyList()
        val patterns = network.patternsByStop[stopId] ?: return emptyList()
        val t = serviceSeconds(nowMs)
        val result = ArrayList<Arrival>()

        // 1) Real-time predictions from TripUpdates.
        val rtByKey = HashMap<String, MutableList<RtPrediction>>()
        val rtWindowEnd = nowMs + horizonSeconds * 1000L
        predictionsByStop[stopId].orEmpty().forEach { pred ->
            if (pred.timeMs < nowMs - 30_000L || pred.timeMs > rtWindowEnd) return@forEach
            if (lineFilter != null && pred.routeId !in lineFilter) return@forEach
            val line = network.linesById[pred.routeId] ?: return@forEach
            val dirIndex = line.directions.indexOfFirst { it.gtfsDirectionId == pred.directionId }
            if (dirIndex < 0) return@forEach
            rtByKey.getOrPut("${pred.routeId}|$dirIndex") { ArrayList() }.add(pred)
        }

        val rtKeysWithData = HashSet<String>()
        rtByKey.forEach { (key, preds) ->
            val routeId = key.substringBefore('|')
            val dirIndex = key.substringAfter('|').toIntOrNull() ?: return@forEach
            val line = network.linesById[routeId] ?: return@forEach
            val direction = line.directions.getOrNull(dirIndex) ?: return@forEach
            val stopIndex = direction.stops.indexOfFirst { it.stopId == stopId }
            if (stopIndex < 0 || stopIndex >= direction.stops.lastIndex) return@forEach
            val list = preds.sortedBy { it.timeMs }.take(perLineDirection)
            if (list.isEmpty()) return@forEach
            rtKeysWithData.add(key)
            list.forEach { pred ->
                val eta = ((pred.timeMs - nowMs) / 1000.0).coerceAtLeast(0.0).roundToInt()
                result.add(
                    Arrival(
                        id = "rt:${pred.tripId}:$stopId:${pred.timeMs}",
                        lineId = line.id,
                        lineCode = line.code,
                        lineName = line.name,
                        mode = line.mode,
                        lineColor = line.color,
                        headsign = direction.headsign,
                        stopId = stopId,
                        stopName = stop.name,
                        directionIndex = dirIndex,
                        etaSeconds = eta,
                        status = if (pred.hasGps) ArrivalStatus.GPS else ArrivalStatus.ESTIMATED,
                        updatedAgoSeconds = pred.updatedAgoSeconds,
                        delaySeconds = pred.delaySeconds,
                        vehicleId = if (pred.hasGps) pred.vehicleId else null,
                    ),
                )
            }
        }

        // 2) Static timetable fallback for line/directions without live predictions.
        for (pattern in patterns) {
            val line = pattern.line
            if (lineFilter != null && line.id !in lineFilter) continue
            val direction = line.directions.getOrNull(pattern.directionIndex) ?: continue
            val stopIndex = pattern.stopIndex
            if (stopIndex >= direction.stops.lastIndex) continue
            val key = "${line.id}|${pattern.directionIndex}"
            if (key in rtKeysWithData) continue
            val stopOffset = direction.stopCumulativeSeconds[stopIndex].toDouble()
            val headway = direction.headwaySeconds.coerceAtLeast(60)
            val baseK = floor((t - stopOffset - direction.offsetSeconds) / headway).toLong() - 1
            val maxK = baseK + (horizonSeconds / headway) + 4
            var collected = 0
            var k = baseK
            while (k <= maxK && collected < perLineDirection) {
                val schedAtStop = direction.offsetSeconds + k * headway + stopOffset
                if (schedAtStop >= t - 5.0 && schedAtStop <= t + horizonSeconds) {
                    val inWindow = direction.serviceEndSeconds <= 0 ||
                        (schedAtStop >= direction.serviceStartSeconds + stopOffset - 1.0 &&
                            schedAtStop <= direction.serviceEndSeconds - direction.totalSeconds + stopOffset + 1.0)
                    if (inWindow) {
                        val eta = (schedAtStop - t).coerceAtLeast(0.0).roundToInt()
                        result.add(
                            Arrival(
                                id = "sched:${line.id}:${pattern.directionIndex}:$k:$stopId",
                                lineId = line.id,
                                lineCode = line.code,
                                lineName = line.name,
                                mode = line.mode,
                                lineColor = line.color,
                                headsign = direction.headsign,
                                stopId = stopId,
                                stopName = stop.name,
                                directionIndex = pattern.directionIndex,
                                etaSeconds = eta,
                                status = ArrivalStatus.SCHEDULED,
                                updatedAgoSeconds = 0,
                                delaySeconds = 0,
                                vehicleId = null,
                            ),
                        )
                        collected++
                    }
                }
                k++
            }
        }

        return result
            .sortedWith(compareBy<Arrival> { it.etaSeconds }.thenBy { it.lineCode }.thenBy { it.headsign })
            .take(60)
    }

    override fun vehiclesForLine(lineId: String, directionIndex: Int, nowMs: Long): List<VehicleOnMap> {
        val line = network.linesById[lineId] ?: return emptyList()
        val direction = line.directions.getOrNull(directionIndex) ?: return emptyList()
        val vehicles = vehiclesByRouteDir["$lineId|${direction.gtfsDirectionId}"].orEmpty()
        if (vehicles.isEmpty()) return emptyList()
        val shape = direction.shape
        val cumulative = direction.shapeCumulativeMeters
        val total = cumulative.lastOrNull()?.takeIf { it > 1.0 } ?: return emptyList()
        val result = ArrayList<VehicleOnMap>(vehicles.size)
        vehicles.forEach { v ->
            val stop = v.stopId
            var nearestStop = -1
            var nearestStopDistance = Double.POSITIVE_INFINITY
            direction.stops.forEachIndexed { idx, s ->
                val d = Geo.distanceMeters(s.position, LatLng(v.lat, v.lon))
                if (d < nearestStopDistance) {
                    nearestStopDistance = d
                    nearestStop = idx
                }
            }
            // If the feed tells us the current stop, use it for a better "next stop".
            val currentIdx = if (stop != null) direction.stops.indexOfFirst { it.stopId == stop } else -1
            val passedIdx = if (currentIdx >= 0) currentIdx else nearestStop
            val nextIdx = (passedIdx + 1).coerceAtMost(direction.stops.lastIndex)
            val nextStop = direction.stops.getOrNull(nextIdx)
            val position = LatLng(v.lat, v.lon)
            val etaNext = if (nextStop != null) {
                (Geo.distanceMeters(position, nextStop.position) / 6.5).roundToInt().coerceAtLeast(0)
            } else 0
            var nearestShape = 0
            var nearestShapeDist = Double.POSITIVE_INFINITY
            for (i in shape.indices) {
                val d = Geo.distanceMeters(shape[i], position)
                if (d < nearestShapeDist) {
                    nearestShapeDist = d
                    nearestShape = i
                }
            }
            val ahead = shape[(nearestShape + 1).coerceAtMost(shape.lastIndex)]
            val behind = shape[(nearestShape - 1).coerceAtLeast(0)]
            val bearing = if (v.bearing != 0f) v.bearing else if (ahead != behind) Geo.bearingDegrees(behind, ahead) else 0f
            val delay = tripDelayByTrip[v.tripId] ?: 0
            result.add(
                VehicleOnMap(
                    id = v.vehicleId ?: v.entityId,
                    lineId = line.id,
                    lineCode = line.code,
                    lineColor = line.color,
                    directionIndex = directionIndex,
                    headsign = direction.headsign,
                    position = position,
                    bearing = bearing,
                    progress = (cumulative[nearestShape] / total).toFloat().coerceIn(0f, 1f),
                    nextStopName = if (passedIdx >= direction.stops.lastIndex) "Capolinea" else (nextStop?.name ?: "Capolinea"),
                    etaNextStopSeconds = if (passedIdx >= direction.stops.lastIndex) 0 else etaNext,
                    delaySeconds = delay,
                ),
            )
        }
        return result.sortedBy { it.progress }
    }

    override fun activeVehicleCount(lineId: String, nowMs: Long): Int = vehiclesByRoute[lineId]?.size ?: 0

    override fun nearbyStops(position: LatLng, nowMs: Long, limit: Int, radiusMeters: Double): List<NearbyStop> {
        val latDelta = radiusMeters / 111_000.0
        val lonDelta = radiusMeters / (111_000.0 * kotlin.math.cos(Math.toRadians(position.lat)).coerceAtLeast(0.1))
        val candidates = network.stops.asSequence()
            .filter {
                kotlin.math.abs(it.position.lat - position.lat) <= latDelta &&
                    kotlin.math.abs(it.position.lon - position.lon) <= lonDelta
            }
            .map { it to Geo.distanceMeters(position, it.position) }
            .filter { it.second <= radiusMeters }
            .sortedBy { it.second }
            .take(limit)
            .toList()
        return candidates.map { (stop, distance) ->
            NearbyStop(
                stop = stop,
                distanceMeters = distance.roundToInt(),
                nextArrivals = arrivalsAt(stop.id, nowMs, perLineDirection = 1, horizonSeconds = 1800).take(3),
            )
        }
    }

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
