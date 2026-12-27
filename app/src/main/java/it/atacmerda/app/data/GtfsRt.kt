package it.atacmerda.app.data

import java.io.ByteArrayOutputStream
import java.net.HttpURLConnection
import java.net.URL

/** Models decoded from the official GTFS-Realtime protobuf feeds. */
data class RtVehicle(
    val entityId: String,
    val tripId: String?,
    val routeId: String?,
    val directionId: Int,
    val vehicleId: String?,
    val vehicleLabel: String?,
    val lat: Double,
    val lon: Double,
    val bearing: Float,
    val timestampSec: Long,
    val currentStopSequence: Int?,
    val stopId: String?,
)

data class RtStopUpdate(
    val stopSequence: Int?,
    val stopId: String?,
    val arrivalSec: Long?,
    val departureSec: Long?,
    val delaySec: Int?,
    val scheduleRelationship: Int,
)

data class RtTripUpdate(
    val tripId: String?,
    val routeId: String?,
    val directionId: Int,
    val vehicleId: String?,
    val timestampSec: Long?,
    val delaySec: Int?,
    val stopUpdates: List<RtStopUpdate>,
)

class RtSnapshot(
    val fetchedAtMs: Long,
    val vehicles: List<RtVehicle>,
    val tripUpdates: List<RtTripUpdate>,
)

/** Minimal protobuf wire reader: enough to decode the GTFS-RT messages we use. */
internal class ProtoField(
    val number: Int,
    val wire: Int,
    val intValue: Long = 0L,
    val floatValue: Float = 0f,
    val bytes: ByteArray? = null,
)

internal fun parseProto(bytes: ByteArray): List<ProtoField> {
    val result = ArrayList<ProtoField>()
    var pos = 0
    val n = bytes.size
    while (pos < n) {
        var key = 0L
        var shift = 0
        while (true) {
            if (pos >= n) return result
            val b = bytes[pos++].toInt() and 0xFF
            key = key or ((b and 0x7F).toLong() shl shift)
            if (b and 0x80 == 0) break
            shift += 7
            if (shift >= 64) break
        }
        val number = (key ushr 3).toInt()
        val wire = (key and 7).toInt()
        when (wire) {
            0 -> {
                var v = 0L
                var s = 0
                while (true) {
                    if (pos >= n) return result
                    val b = bytes[pos++].toInt() and 0xFF
                    v = v or ((b and 0x7F).toLong() shl s)
                    if (b and 0x80 == 0) break
                    s += 7
                    if (s >= 64) break
                }
                result.add(ProtoField(number, wire, intValue = v))
            }
            1 -> {
                if (pos + 8 > n) return result
                pos += 8
            }
            2 -> {
                var len = 0L
                var s = 0
                while (true) {
                    if (pos >= n) return result
                    val b = bytes[pos++].toInt() and 0xFF
                    len = len or ((b and 0x7F).toLong() shl s)
                    if (b and 0x80 == 0) break
                    s += 7
                    if (s >= 64) break
                }
                val l = len.toInt()
                if (l < 0 || pos + l > n) return result
                result.add(ProtoField(number, wire, bytes = bytes.copyOfRange(pos, pos + l)))
                pos += l
            }
            5 -> {
                if (pos + 4 > n) return result
                val bits = (bytes[pos].toInt() and 0xFF) or
                    ((bytes[pos + 1].toInt() and 0xFF) shl 8) or
                    ((bytes[pos + 2].toInt() and 0xFF) shl 16) or
                    ((bytes[pos + 3].toInt() and 0xFF) shl 24)
                pos += 4
                result.add(ProtoField(number, wire, floatValue = Float.fromBits(bits)))
            }
            else -> return result
        }
    }
    return result
}

private fun ProtoField.text(): String = bytes?.toString(Charsets.UTF_8).orEmpty()

internal data class RtTripDescriptor(val tripId: String?, val routeId: String?, val directionId: Int, val startTime: String?)

internal fun parseTripDescriptor(bytes: ByteArray): RtTripDescriptor {
    var tripId: String? = null
    var routeId: String? = null
    var directionId = 0
    var startTime: String? = null
    for (f in parseProto(bytes)) {
        when (f.number) {
            1 -> tripId = f.text()
            2 -> startTime = f.text()
            5 -> routeId = f.text()
            6 -> directionId = f.intValue.toInt()
        }
    }
    return RtTripDescriptor(tripId, routeId, directionId, startTime)
}

private fun parseStopTimeEvent(bytes: ByteArray): Triple<Int?, Long?, Int?> {
    var delay: Int? = null
    var time: Long? = null
    var uncertainty: Int? = null
    for (f in parseProto(bytes)) {
        when (f.number) {
            1 -> delay = f.intValue.toInt()
            2 -> time = f.intValue
            3 -> uncertainty = f.intValue.toInt()
        }
    }
    return Triple(delay, time, uncertainty)
}

internal fun decodeGtfsRt(
    vehicleBytes: ByteArray?,
    tripUpdateBytes: ByteArray?,
    nowMs: Long,
): RtSnapshot {
    val vehicles = ArrayList<RtVehicle>()
    val tripUpdates = ArrayList<RtTripUpdate>()
    var headerTimestamp = 0L

    if (vehicleBytes != null) {
        for (top in parseProto(vehicleBytes)) {
            if (top.number == 1) {
                for (hf in parseProto(top.bytes ?: continue)) if (hf.number == 3) headerTimestamp = hf.intValue
            }
            if (top.number != 2) continue
            val entity = top.bytes ?: continue
            var entityId = ""
            var vpBytes: ByteArray? = null
            for (f in parseProto(entity)) {
                when (f.number) {
                    1 -> entityId = f.text()
                    4 -> vpBytes = f.bytes
                }
            }
            val vp = vpBytes ?: continue
            var trip = RtTripDescriptor(null, null, 0, null)
            var lat = Double.NaN
            var lon = Double.NaN
            var bearing = 0f
            var currentStopSequence: Int? = null
            var timestamp = 0L
            var stopId: String? = null
            var vehicleId: String? = null
            var vehicleLabel: String? = null
            for (f in parseProto(vp)) {
                when (f.number) {
                    1 -> f.bytes?.let { trip = parseTripDescriptor(it) }
                    2 -> for (pf in parseProto(f.bytes ?: continue)) {
                        when (pf.number) {
                            1 -> lat = pf.floatValue.toDouble()
                            2 -> lon = pf.floatValue.toDouble()
                            3 -> bearing = pf.floatValue
                        }
                    }
                    3 -> currentStopSequence = f.intValue.toInt()
                    5 -> timestamp = f.intValue
                    7 -> stopId = f.text().takeIf { it.isNotEmpty() }
                    8 -> for (vf in parseProto(f.bytes ?: continue)) {
                        when (vf.number) {
                            1 -> vehicleId = vf.text().takeIf { it.isNotEmpty() }
                            2 -> vehicleLabel = vf.text().takeIf { it.isNotEmpty() }
                        }
                    }
                }
            }
            if (!lat.isNaN() && !lon.isNaN()) {
                vehicles.add(
                    RtVehicle(
                        entityId = entityId,
                        tripId = trip.tripId,
                        routeId = trip.routeId,
                        directionId = trip.directionId,
                        vehicleId = vehicleId ?: vehicleLabel ?: entityId,
                        vehicleLabel = vehicleLabel,
                        lat = lat,
                        lon = lon,
                        bearing = bearing,
                        timestampSec = if (timestamp > 0) timestamp else headerTimestamp,
                        currentStopSequence = currentStopSequence,
                        stopId = stopId,
                    ),
                )
            }
        }
    }

    if (tripUpdateBytes != null) {
        for (top in parseProto(tripUpdateBytes)) {
            if (top.number != 2) continue
            val entity = top.bytes ?: continue
            var tuBytes: ByteArray? = null
            for (f in parseProto(entity)) if (f.number == 3) tuBytes = f.bytes
            val tu = tuBytes ?: continue
            var trip = RtTripDescriptor(null, null, 0, null)
            var vehicleId: String? = null
            var timestamp: Long? = null
            var delay: Int? = null
            val updates = ArrayList<RtStopUpdate>()
            for (f in parseProto(tu)) {
                when (f.number) {
                    1 -> f.bytes?.let { trip = parseTripDescriptor(it) }
                    2 -> {
                        val stu = f.bytes ?: continue
                        var seq: Int? = null
                        var stopId: String? = null
                        var arrivalSec: Long? = null
                        var departureSec: Long? = null
                        var delaySec: Int? = null
                        var schedRel = 0
                        for (sf in parseProto(stu)) {
                            when (sf.number) {
                                1 -> seq = sf.intValue.toInt()
                                2 -> {
                                    val (d, t, _) = parseStopTimeEvent(sf.bytes ?: continue)
                                    arrivalSec = t
                                    if (d != null) delaySec = d
                                }
                                3 -> {
                                    val (d, t, _) = parseStopTimeEvent(sf.bytes ?: continue)
                                    departureSec = t
                                    if (d != null) delaySec = d
                                }
                                4 -> stopId = sf.text().takeIf { it.isNotEmpty() }
                                5 -> schedRel = sf.intValue.toInt()
                            }
                        }
                        updates.add(RtStopUpdate(seq, stopId, arrivalSec, departureSec, delaySec, schedRel))
                    }
                    3 -> for (vf in parseProto(f.bytes ?: continue)) {
                        if (vf.number == 1) vehicleId = vf.text().takeIf { it.isNotEmpty() }
                    }
                    4 -> timestamp = f.intValue
                    5 -> delay = f.intValue.toInt()
                }
            }
            tripUpdates.add(
                RtTripUpdate(
                    tripId = trip.tripId,
                    routeId = trip.routeId,
                    directionId = trip.directionId,
                    vehicleId = vehicleId,
                    timestampSec = timestamp,
                    delaySec = delay,
                    stopUpdates = updates,
                ),
            )
        }
    }

    return RtSnapshot(
        fetchedAtMs = if (headerTimestamp > 0 && headerTimestamp * 1000L > nowMs - 10 * 60_000L) headerTimestamp * 1000L else nowMs,
        vehicles = vehicles,
        tripUpdates = tripUpdates,
    )
}

/** Official Roma Mobilita GTFS-RT feeds (public, updated about once per minute). */
class RealtimeRepository(
    private val vehicleUrl: String = "https://romamobilita.it/sites/default/files/rome_rtgtfs_vehicle_positions_feed.pb",
    private val tripUpdatesUrl: String = "https://romamobilita.it/sites/default/files/rome_rtgtfs_trip_updates_feed.pb",
) {
    private val userAgent = "ATAC-merda/1.0 (open source Android app; GTFS-RT client)"

    fun fetch(): Result<RtSnapshot> = runCatching {
        val now = System.currentTimeMillis()
        val vehicleBytes = runCatching { httpGet(vehicleUrl) }.getOrNull()
        val updateBytes = runCatching { httpGet(tripUpdatesUrl) }.getOrNull()
        if (vehicleBytes == null && updateBytes == null) error("Feed real-time non raggiungibili")
        decodeGtfsRt(vehicleBytes, updateBytes, now)
    }

    private fun httpGet(url: String): ByteArray {
        val conn = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 12_000
            readTimeout = 20_000
            setRequestProperty("User-Agent", userAgent)
            setRequestProperty("Accept", "*/*")
            instanceFollowRedirects = true
        }
        try {
            val code = conn.responseCode
            if (code !in 200..299) error("HTTP $code for $url")
            conn.inputStream.use { input ->
                val out = ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val read = input.read(buf)
                    if (read < 0) break
                    out.write(buf, 0, read)
                }
                return out.toByteArray()
            }
        } finally {
            conn.disconnect()
        }
    }
}
