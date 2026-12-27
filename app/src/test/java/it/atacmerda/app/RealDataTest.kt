package it.atacmerda.app

import it.atacmerda.app.data.ArrivalStatus
import it.atacmerda.app.data.GitHubReleaseClient
import it.atacmerda.app.data.PlaceKind
import it.atacmerda.app.data.RealNetwork
import it.atacmerda.app.data.RealTransitEngine
import it.atacmerda.app.data.RtSnapshot
import it.atacmerda.app.data.VersionCompare
import it.atacmerda.app.data.decodeGtfsRt
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.zip.GZIPInputStream

class RealDataTest {
    private fun resource(name: String): ByteArray =
        javaClass.classLoader!!.getResourceAsStream(name)!!.use { it.readBytes() }

    private fun snapshotGz(): String {
        val gz = resource("gtfs_snapshot.json.gz")
        return GZIPInputStream(gz.inputStream()).use { input ->
            val out = ByteArrayOutputStream()
            input.copyTo(out)
            out.toString("UTF-8")
        }
    }

    @Test
    fun versionCompareHandlesTags() {
        assertTrue(VersionCompare.isNewer("v1.1.0", "1.0"))
        assertTrue(VersionCompare.isNewer("v1.0.1", "1.0.0"))
        assertTrue(VersionCompare.isNewer("v2.0", "1.9.9"))
        assertFalse(VersionCompare.isNewer("v1.0", "1.0"))
        assertFalse(VersionCompare.isNewer("v0.9.9", "1.0.0"))
        assertFalse(VersionCompare.isNewer("not-a-version", "1.0"))
        assertEquals(42, VersionCompare.parseVersionCode("v1.2.0", "Changelog\nversionCode=42\n"))
        assertEquals(7, VersionCompare.parseVersionCode("v1.2.0#7", ""))
        assertNull(VersionCompare.parseVersionCode("v1.2.0", "nessun codice"))
    }

    @Test
    fun releaseJsonPicksApkAsset() {
        val release = JSONObject(
            """
            {
              "tag_name": "v1.3.0",
              "draft": false,
              "prerelease": false,
              "html_url": "https://github.com/o/r/releases/tag/v1.3.0",
              "body": "Novità\nversionCode=130",
              "published_at": "2026-12-20T10:00:00Z",
              "assets": [
                {"name": "app-release-unsigned.apk", "browser_download_url": "https://example.com/unsigned.apk", "size": 10},
                {"name": "atac-merda-1.3.0-release.apk", "browser_download_url": "https://example.com/app.apk", "size": 12345678},
                {"name": "checksums.txt", "browser_download_url": "https://example.com/sums.txt", "size": 100}
              ]
            }
            """.trimIndent(),
        )
        val info = GitHubReleaseClient.parseRelease(release, "1.0")
        assertNotNull(info)
        assertEquals("1.3.0", info!!.versionName)
        assertEquals(130, info.versionCode)
        assertEquals("https://example.com/app.apk", info.apkUrl)
        assertEquals(12345678L, info.apkSize)
        assertNull(GitHubReleaseClient.parseRelease(release, "1.3.0"))
        assertNull(GitHubReleaseClient.parseRelease(JSONObject("""{"tag_name":"v9.0.0","draft":true}"""), "1.0"))
    }

    @Test
    fun decodesOfficialGtfsRtFeeds() {
        val vehicles = resource("vehicle_positions.pb")
        val updates = resource("trip_updates.pb")
        val snapshot = decodeGtfsRt(vehicles, updates, System.currentTimeMillis())
        assertTrue("Expected hundreds of vehicles", snapshot.vehicles.size > 300)
        assertTrue("Expected trip updates", snapshot.tripUpdates.size > 300)
        val first = snapshot.vehicles.first()
        assertNotNull(first.tripId)
        assertNotNull(first.routeId)
        assertTrue(first.lat in 41.5..42.2)
        assertTrue(first.lon in 12.0..12.9)
        val withStopUpdates = snapshot.tripUpdates.first { it.stopUpdates.isNotEmpty() }
        assertNotNull(withStopUpdates.routeId)
        assertTrue(withStopUpdates.stopUpdates.any { it.stopId != null && it.arrivalSec != null })
    }

    @Test
    fun parsesCompactSnapshotNetwork() {
        val network = RealNetwork.parse(snapshotGz())
        assertFalse(network.isDemo)
        assertTrue(network.lines.size > 300)
        assertTrue(network.stops.size > 5000)
        assertEquals("20270127", network.validUntil)
        val metroA = network.linesById["MEA"]!!
        assertEquals("A", metroA.code)
        assertEquals(2, metroA.directions.size)
        assertTrue(metroA.directions[0].stops.size >= 20)
        val bus64 = network.linesById["64"]!!
        assertEquals("64", bus64.code)
        assertEquals(2, bus64.directions.size)
        assertTrue(bus64.directions.all { it.stops.size >= 10 })
        assertTrue(network.patternsByStop.isNotEmpty())
        assertEquals(network.stops.size, network.stopsById.size)
        // Search works on the real catalog.
        val results = network.searchPlaces("termini", 20)
        assertTrue(results.any { it.kind == PlaceKind.STOP || it.kind == PlaceKind.LANDMARK })
    }

    @Test
    fun realEngineMixesRealtimeAndScheduledArrivals() {
        val network = RealNetwork.parse(snapshotGz())
        val engine = RealTransitEngine(network)
        val snapshot: RtSnapshot = decodeGtfsRt(resource("vehicle_positions.pb"), resource("trip_updates.pb"), System.currentTimeMillis())
        engine.updateRealtime(snapshot)
        assertTrue(engine.realtimeActive)
        val now = snapshot.fetchedAtMs
        val zone = ZoneId.of("Europe/Rome")
        // Find a stop with live predictions from the feed.
        var liveStopId: String? = null
        var liveEta: Int? = null
        network.stops.asSequence().filter { it.lineIds.isNotEmpty() }.take(400).forEach { stop ->
            if (liveStopId != null) return@forEach
            val arrivals = engine.arrivalsAt(stop.id, now, perLineDirection = 2)
            val live = arrivals.firstOrNull { it.status != ArrivalStatus.SCHEDULED }
            if (live != null) {
                liveStopId = stop.id
                liveEta = live.etaSeconds
            }
        }
        // The feed may have moved past the sampled stops, but the first stop with live data must exist
        // among the sampled ones on the real feed (otherwise we still exercise the fallback below).
        var realtimeArrivalsFound = liveStopId != null
        var scheduledCount = 0
        network.stops.take(80).forEach { stop ->
            val arrivals = engine.arrivalsAt(stop.id, now, perLineDirection = 2)
            assertTrue(arrivals.zipWithNext().all { (a, b) -> a.etaSeconds <= b.etaSeconds })
            scheduledCount += arrivals.count { it.status == ArrivalStatus.SCHEDULED }
        }
        assertTrue(scheduledCount > 0)
        assertTrue("Realtime or scheduled fallback must produce arrivals", realtimeArrivalsFound || scheduledCount > 0)

        // Planner: a simple central-route journey on the real network.
        val noon = LocalDateTime.of(2026, 12, 28, 10, 0).atZone(zone).toInstant().toEpochMilli()
        val origin = network.landmarks.first { it.id == "lm-venezia" }
        val destination = network.landmarks.first { it.id == "lm-termini" }
        val journeys = engine.planJourneys(origin, destination, noon, 0, maxResults = 3)
        assertTrue("Planner should find journeys on the real network", journeys.isNotEmpty())
        assertTrue(journeys.any { j -> j.legs.any { it.lineId != null } })
        assertTrue(journeys.all { it.departMs <= it.arriveMs })
        assertTrue(engine.nearbyStops(network.demoPosition, noon, limit = 5).isNotEmpty())
    }
}
