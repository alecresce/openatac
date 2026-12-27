package it.atacmerda.app.data

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

object Geo {
    private const val EARTH_RADIUS_M = 6_371_000.0

    fun distanceMeters(a: LatLng, b: LatLng): Double {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLat = lat2 - lat1
        val dLon = Math.toRadians(b.lon - a.lon)
        val h = sin(dLat / 2) * sin(dLat / 2) + cos(lat1) * cos(lat2) * sin(dLon / 2) * sin(dLon / 2)
        return 2 * EARTH_RADIUS_M * atan2(sqrt(h), sqrt(1 - h))
    }

    fun bearingDegrees(a: LatLng, b: LatLng): Float {
        val lat1 = Math.toRadians(a.lat)
        val lat2 = Math.toRadians(b.lat)
        val dLon = Math.toRadians(b.lon - a.lon)
        val y = sin(dLon) * cos(lat2)
        val x = cos(lat1) * sin(lat2) - sin(lat1) * cos(lat2) * cos(dLon)
        return ((Math.toDegrees(atan2(y, x)) + 360.0) % 360.0).toFloat()
    }

    fun cumulativeMeters(points: List<LatLng>): DoubleArray {
        val out = DoubleArray(points.size)
        for (i in 1 until points.size) {
            out[i] = out[i - 1] + distanceMeters(points[i - 1], points[i])
        }
        return out
    }

    /**
     * Builds a smooth Catmull-Rom polyline through the stops and returns, for each stop,
     * its index in the resulting shape. Stops are kept exactly on the curve.
     */
    fun smoothShape(stops: List<LatLng>, steps: Int = 8): Pair<List<LatLng>, IntArray> {
        if (stops.size < 2) return stops to IntArray(stops.size)
        val result = ArrayList<LatLng>((stops.size - 1) * steps + 1)
        val stopIndexes = IntArray(stops.size)
        for (i in 0 until stops.size - 1) {
            val p0 = stops[(i - 1).coerceAtLeast(0)]
            val p1 = stops[i]
            val p2 = stops[i + 1]
            val p3 = stops[(i + 2).coerceAtMost(stops.lastIndex)]
            stopIndexes[i] = result.size
            for (s in 0 until steps) {
                val t = s.toDouble() / steps
                result += catmullRom(p0, p1, p2, p3, t)
            }
        }
        stopIndexes[stops.lastIndex] = result.size
        result += stops.last()
        return result to stopIndexes
    }

    private fun catmullRom(p0: LatLng, p1: LatLng, p2: LatLng, p3: LatLng, t: Double): LatLng {
        val t2 = t * t
        val t3 = t2 * t
        fun axis(a: Double, b: Double, c: Double, d: Double): Double =
            0.5 * ((2 * b) + (-a + c) * t + (2 * a - 5 * b + 4 * c - d) * t2 + (-a + 3 * b - 3 * c + d) * t3)
        return LatLng(axis(p0.lat, p1.lat, p2.lat, p3.lat), axis(p0.lon, p1.lon, p2.lon, p3.lon))
    }

    /** Index i such that cumulative[i] <= distance < cumulative[i + 1] (clamped). */
    fun segmentIndex(cumulative: DoubleArray, distance: Double): Int {
        if (cumulative.size < 2) return 0
        val d = distance.coerceIn(0.0, cumulative.last())
        var lo = 0
        var hi = cumulative.size - 1
        while (lo + 1 < hi) {
            val mid = (lo + hi) ushr 1
            if (cumulative[mid] <= d) lo = mid else hi = mid
        }
        return lo
    }

    fun pointAtDistance(shape: List<LatLng>, cumulative: DoubleArray, distance: Double): LatLng {
        if (shape.isEmpty()) return LatLng(0.0, 0.0)
        if (shape.size == 1) return shape[0]
        val i = segmentIndex(cumulative, distance)
        val j = (i + 1).coerceAtMost(shape.lastIndex)
        val segLen = cumulative[j] - cumulative[i]
        if (segLen <= 0.0) return shape[j]
        val fraction = ((distance - cumulative[i]) / segLen).coerceIn(0.0, 1.0)
        val a = shape[i]
        val b = shape[j]
        return LatLng(a.lat + (b.lat - a.lat) * fraction, a.lon + (b.lon - a.lon) * fraction)
    }
}
