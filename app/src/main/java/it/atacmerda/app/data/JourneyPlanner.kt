package it.atacmerda.app.data

import java.util.PriorityQueue
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.roundToLong

/**
 * Time-dependent earliest-arrival planner over the real GTFS network (Dijkstra on stops).
 * Rides are relaxed to every downstream stop of a pattern, footpaths connect stops within 300 m.
 * Alternative journeys are obtained by briefly banning each line used by the best option.
 */
class JourneyPlanner(
    private val network: TransitNetwork,
    private val footpaths: Map<String, List<Pair<String, Int>>>,
) {
    private enum class EdgeType { START, WALK, RIDE }

    private data class PatternAtStop(
        val line: TransitLine,
        val directionIndex: Int,
        val stopIndex: Int,
    )

    private data class Edge(
        val type: EdgeType,
        val fromStopId: String,
        val toStopId: String,
        val walkSeconds: Int = 0,
        val pattern: PatternAtStop? = null,
        val departService: Double = 0.0,
        val arriveService: Double = 0.0,
    )

    private data class QueueNode(val stopId: String, val usedTransit: Boolean, val time: Double)

    private data class Prev(val edge: Edge, val prevKey: String?)

    private fun stateKey(stopId: String, usedTransit: Boolean) = if (usedTransit) "$stopId|1" else "$stopId|0"

    private val patternsByStop: Map<String, List<PatternAtStop>> by lazy {
        val map = HashMap<String, MutableList<PatternAtStop>>()
        network.lines.forEach { line ->
            line.directions.forEachIndexed { dirIndex, direction ->
                direction.stops.forEachIndexed { stopIndex, stop ->
                    map.getOrPut(stop.stopId) { ArrayList() }.add(PatternAtStop(line, dirIndex, stopIndex))
                }
            }
        }
        map
    }

    fun plan(
        origin: Place,
        destination: Place,
        nowMs: Long,
        t0: Double,
        departureOffsetSeconds: Int,
        maxResults: Int,
    ): List<Journey> {
        val baseEpochMs = nowMs + departureOffsetSeconds * 1000L
        val candidates = ArrayList<Journey>()

        val fastest = search(origin, destination, nowMs, t0, baseEpochMs, emptySet())
        if (fastest != null) candidates += fastest

        if (fastest != null) {
            val usedLines = fastest.legs.mapNotNull { it.lineId }.distinct()
            usedLines.take(3).forEach { banned ->
                val alternative = search(origin, destination, nowMs, t0, baseEpochMs, setOf(banned))
                if (alternative != null) candidates += alternative
            }
        }

        val straightMeters = Geo.distanceMeters(origin.position, destination.position)
        if (origin.id != destination.id && straightMeters in 1.0..1500.0) {
            val seconds = ceil(straightMeters / 1.3).toInt().coerceAtLeast(1)
            val arrive = baseEpochMs + seconds * 1000L
            candidates += Journey(
                id = "walk-${origin.id}-${destination.id}",
                origin = origin,
                destination = destination,
                legs = listOf(
                    JourneyLeg(
                        type = LegType.WALK,
                        fromName = origin.name,
                        toName = destination.name,
                        departMs = baseEpochMs,
                        arriveMs = arrive,
                        walkMeters = straightMeters.roundToInt(),
                        instruction = "A piedi fino a ${destination.name}",
                    ),
                ),
                departMs = baseEpochMs,
                arriveMs = arrive,
                walkMeters = straightMeters.roundToInt(),
                walkSeconds = seconds,
                transfers = 0,
            )
        }

        val dedup = LinkedHashMap<String, Journey>()
        for (journey in candidates) {
            val transit = journey.legs.filter { it.type == LegType.TRANSIT }
            val signature = if (transit.isEmpty()) {
                "walk:${journey.walkMeters / 50}"
            } else {
                transit.joinToString("-") { "${it.lineId}:${it.stops.first().stopId}>${it.stops.last().stopId}" }
            }
            // Keep the earliest option for each line/boarding combination.
            val existing = dedup[signature]
            if (existing == null || journey.arriveMs < existing.arriveMs) dedup[signature] = journey
        }

        return dedup.values
            .sortedWith(compareBy<Journey> { it.arriveMs }.thenBy { it.transfers }.thenBy { it.walkSeconds })
            .take(maxResults)
    }

    private fun search(
        origin: Place,
        destination: Place,
        nowMs: Long,
        t0: Double,
        baseEpochMs: Long,
        bannedLineIds: Set<String>,
    ): Journey? {
        val originCandidates = candidateStops(origin, max = 6)
        val destinationCandidates = candidateStops(destination, max = 8)
        if (originCandidates.isEmpty() || destinationCandidates.isEmpty()) return null

        // Two-layer Dijkstra: layer 0 = only walking so far, layer 1 = at least one ride taken.
        // Requiring layer 1 at the destination guarantees a real transit itinerary even when a
        // pure walk would be faster (the walk-only option is added separately in plan()).
        val best = HashMap<String, Double>(originCandidates.size * 4)
        val prev = HashMap<String, Prev>()
        val queue = PriorityQueue<QueueNode>(
            compareBy<QueueNode> { it.time }.thenBy { it.stopId }.thenBy { it.usedTransit },
        )
        val settled = HashSet<String>()

        for ((stopId, walkSeconds) in originCandidates) {
            val ready = t0 + walkSeconds
            val key = stateKey(stopId, false)
            if (ready < (best[key] ?: Double.POSITIVE_INFINITY)) {
                best[key] = ready
                prev[key] = Prev(
                    Edge(
                        type = EdgeType.START,
                        fromStopId = ORIGIN_NODE,
                        toStopId = stopId,
                        walkSeconds = walkSeconds,
                        departService = t0,
                        arriveService = ready,
                    ),
                    prevKey = null,
                )
                queue.add(QueueNode(stopId, false, ready))
            }
        }

        while (queue.isNotEmpty()) {
            val node = queue.poll() ?: break
            val nodeKey = stateKey(node.stopId, node.usedTransit)
            if (node.time > (best[nodeKey] ?: Double.POSITIVE_INFINITY) + 1e-6) continue
            if (!settled.add(nodeKey)) continue

            // Transfer on foot (or reach another stop nearby); stays in the same layer.
            for ((otherStopId, walkSeconds) in footpaths[node.stopId].orEmpty()) {
                val candidate = node.time + walkSeconds
                val otherKey = stateKey(otherStopId, node.usedTransit)
                if (candidate + 1e-6 < (best[otherKey] ?: Double.POSITIVE_INFINITY)) {
                    best[otherKey] = candidate
                    prev[otherKey] = Prev(
                        Edge(
                            type = EdgeType.WALK,
                            fromStopId = node.stopId,
                            toStopId = otherStopId,
                            walkSeconds = walkSeconds,
                            departService = node.time,
                            arriveService = candidate,
                        ),
                        prevKey = nodeKey,
                    )
                    queue.add(QueueNode(otherStopId, node.usedTransit, candidate))
                }
            }

            // Board any line pattern serving this stop; boarding moves to the transit layer.
            for (pattern in patternsByStop[node.stopId].orEmpty()) {
                if (pattern.line.id in bannedLineIds) continue
                val direction = pattern.line.directions[pattern.directionIndex]
                if (pattern.stopIndex >= direction.stops.lastIndex) continue
                val firstOffset = direction.stopCumulativeSeconds[pattern.stopIndex].toDouble()
                val k = ceil((node.time - direction.offsetSeconds - firstOffset) / direction.headwaySeconds - 1e-9).toLong()
                val departService = direction.offsetSeconds + k * direction.headwaySeconds + firstOffset
                if (direction.serviceEndSeconds > 0 &&
                    (departService < direction.serviceStartSeconds + firstOffset - 1.0 ||
                        departService > direction.serviceEndSeconds + firstOffset + 1.0)
                ) continue
                val baseTime = direction.stopCumulativeSeconds[pattern.stopIndex]
                for (j in pattern.stopIndex + 1 until direction.stops.size) {
                    val toStopId = direction.stops[j].stopId
                    val arriveService = departService + (direction.stopCumulativeSeconds[j] - baseTime)
                    val toKey = stateKey(toStopId, true)
                    if (arriveService + 1e-6 < (best[toKey] ?: Double.POSITIVE_INFINITY)) {
                        best[toKey] = arriveService
                        prev[toKey] = Prev(
                            Edge(
                                type = EdgeType.RIDE,
                                fromStopId = node.stopId,
                                toStopId = toStopId,
                                pattern = pattern,
                                departService = departService,
                                arriveService = arriveService,
                            ),
                            prevKey = nodeKey,
                        )
                        queue.add(QueueNode(toStopId, true, arriveService))
                    }
                }
            }
        }

        var bestDestStop: String? = null
        var bestDestWalk = 0
        var bestTotal = Double.POSITIVE_INFINITY
        for ((stopId, walkSeconds) in destinationCandidates) {
            val arrival = best[stateKey(stopId, true)] ?: continue
            val total = arrival + walkSeconds
            if (total < bestTotal) {
                bestTotal = total
                bestDestStop = stopId
                bestDestWalk = walkSeconds
            }
        }
        val destStopId = bestDestStop ?: return null
        val destArrival = best[stateKey(destStopId, true)] ?: return null

        // Reconstruct edges from destination back to the origin.
        val reversed = ArrayList<Edge>()
        var cursorKey: String? = stateKey(destStopId, true)
        var guard = 0
        while (guard++ < 200) {
            val link = prev[cursorKey] ?: break
            reversed += link.edge
            cursorKey = link.prevKey
            if (cursorKey == null) break
        }
        reversed.reverse()

        val legs = ArrayList<JourneyLeg>()
        fun epoch(serviceSeconds: Double): Long = baseEpochMs + ((serviceSeconds - t0) * 1000.0).roundToLong()

        for (edge in reversed) {
            when (edge.type) {
                EdgeType.START -> {
                    if (edge.walkSeconds > 0) {
                        val toStop = network.stopsById[edge.toStopId] ?: continue
                        legs += JourneyLeg(
                            type = LegType.WALK,
                            fromName = origin.name,
                            toName = toStop.name,
                            departMs = epoch(edge.departService),
                            arriveMs = epoch(edge.arriveService),
                            walkMeters = (edge.walkSeconds * 1.3).roundToInt(),
                            instruction = "A piedi verso ${toStop.name}",
                        )
                    }
                }
                EdgeType.WALK -> {
                    val fromStop = network.stopsById[edge.fromStopId] ?: continue
                    val toStop = network.stopsById[edge.toStopId] ?: continue
                    legs += JourneyLeg(
                        type = LegType.WALK,
                        fromName = fromStop.name,
                        toName = toStop.name,
                        departMs = epoch(edge.departService),
                        arriveMs = epoch(edge.arriveService),
                        walkMeters = (edge.walkSeconds * 1.3).roundToInt().coerceAtLeast(40),
                        instruction = "Cambio a piedi: ${fromStop.name} → ${toStop.name}",
                    )
                }
                EdgeType.RIDE -> {
                    val pattern = edge.pattern ?: continue
                    val line = pattern.line
                    val direction = line.directions[pattern.directionIndex]
                    val fromIndex = pattern.stopIndex
                    val toIndex = direction.stops.indexOfFirst { it.stopId == edge.toStopId }.let { if (it >= 0) it else fromIndex }
                    if (toIndex <= fromIndex) continue
                    val slice = direction.stops.subList(fromIndex, toIndex + 1).toList()
                    legs += JourneyLeg(
                        type = LegType.TRANSIT,
                        fromName = slice.first().name,
                        toName = slice.last().name,
                        departMs = epoch(edge.departService),
                        arriveMs = epoch(edge.arriveService),
                        lineId = line.id,
                        lineCode = line.code,
                        lineName = line.name,
                        lineColor = line.color,
                        mode = line.mode,
                        headsign = direction.headsign,
                        stops = slice,
                        stopIndexes = slice.indices.toList(),
                        instruction = "Prendi ${line.name} direzione ${direction.headsign}",
                    )
                }
            }
        }

        if (bestDestWalk > 0) {
            legs += JourneyLeg(
                type = LegType.WALK,
                fromName = network.stopsById[destStopId]?.name ?: destination.name,
                toName = destination.name,
                departMs = epoch(destArrival),
                arriveMs = epoch(destArrival + bestDestWalk),
                walkMeters = (bestDestWalk * 1.3).roundToInt(),
                instruction = "A piedi fino a ${destination.name}",
            )
        }

        // Consecutive walking edges (origin -> nearby stop -> transfer stop before boarding) are
        // one single walk for the traveller: merge them so the timeline does not repeat "A piedi".
        val mergedLegs = ArrayList<JourneyLeg>(legs.size)
        for (leg in legs) {
            val previous = mergedLegs.lastOrNull()
            if (leg.type == LegType.WALK && previous != null && previous.type == LegType.WALK) {
                mergedLegs[mergedLegs.lastIndex] = previous.copy(
                    toName = leg.toName,
                    arriveMs = leg.arriveMs,
                    walkMeters = previous.walkMeters + leg.walkMeters,
                    instruction = "A piedi verso ${leg.toName}",
                )
            } else {
                mergedLegs += leg
            }
        }

        val transitLegs = mergedLegs.filter { it.type == LegType.TRANSIT }
        if (transitLegs.isEmpty()) return null
        val walkLegs = mergedLegs.filter { it.type == LegType.WALK }
        val walkMeters = walkLegs.sumOf { it.walkMeters }
        val walkSeconds = walkLegs.sumOf { ((it.arriveMs - it.departMs) / 1000L).toInt() }
        val departMs = baseEpochMs
        val arriveMs = mergedLegs.lastOrNull()?.arriveMs ?: return null
        val signature = transitLegs.joinToString("-") { "${it.lineId}:${it.stops.first().stopId}>${it.stops.last().stopId}" }
        return Journey(
            id = "$signature@${departMs / 60_000L}",
            origin = origin,
            destination = destination,
            legs = mergedLegs,
            departMs = departMs,
            arriveMs = arriveMs,
            walkMeters = walkMeters,
            walkSeconds = walkSeconds,
            transfers = (transitLegs.size - 1).coerceAtLeast(0),
        )
    }

    private fun candidateStops(place: Place, max: Int): List<Pair<String, Int>> {
        if (place.kind == PlaceKind.STOP) {
            val id = place.stopId
            if (id != null && network.stopsById.containsKey(id)) return listOf(id to 0)
        }
        return network.stops.asSequence()
            .map { stop -> stop.id to Geo.distanceMeters(place.position, stop.position) }
            .filter { it.second <= 1100.0 }
            .sortedBy { it.second }
            .take(max)
            .map { (id, meters) -> id to ceil(meters / 1.3).toInt() }
            .toList()
    }

    companion object {
        private const val ORIGIN_NODE = "__origin__"
    }
}
