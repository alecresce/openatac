package it.atacmerda.app.data

import kotlin.math.floor
import kotlin.math.roundToInt

/**
 * Walking transfers between stops closer than [maxMeters]. Uses a small geographic grid
 * so it stays fast on the ~8k stops of the real Rome network.
 */
fun buildFootpaths(stops: List<TransitStop>, maxMeters: Double = 300.0): Map<String, List<Pair<String, Int>>> {
    val result = HashMap<String, MutableList<Pair<String, Int>>>(stops.size * 2)
    if (stops.isEmpty()) return result
    val cell = 0.004 // ~440 m in latitude, ~330 m in longitude at Rome's latitude
    val grid = HashMap<Long, MutableList<Int>>()
    fun cellKey(lat: Double, lon: Double): Long {
        val la = floor(lat / cell).toLong()
        val lo = floor(lon / cell).toLong()
        return (la shl 32) xor (lo and 0xFFFFFFFFL)
    }
    stops.forEachIndexed { index, stop ->
        grid.getOrPut(cellKey(stop.position.lat, stop.position.lon)) { ArrayList() }.add(index)
    }
    stops.forEachIndexed { i, a ->
        val la = floor(a.position.lat / cell).toLong()
        val lo = floor(a.position.lon / cell).toLong()
        val neighbors = result.getOrPut(a.id) { ArrayList() }
        for (dLat in -1L..1L) {
            for (dLon in -1L..1L) {
                val bucket = grid[((la + dLat) shl 32) xor ((lo + dLon) and 0xFFFFFFFFL)] ?: continue
                for (j in bucket) {
                    if (j == i) continue
                    val b = stops[j]
                    val distance = Geo.distanceMeters(a.position, b.position)
                    if (distance <= maxMeters) {
                        val seconds = (distance / 1.3 + 35.0).roundToInt().coerceAtLeast(35)
                        neighbors.add(b.id to seconds)
                    }
                }
            }
        }
    }
    return result
}
