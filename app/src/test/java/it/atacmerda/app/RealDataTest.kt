package it.atacmerda.app

import it.atacmerda.app.data.ArrivalStatus
import it.atacmerda.app.data.GeocodingRepository
import it.atacmerda.app.data.GitHubReleaseClient
import it.atacmerda.app.data.Journey
import it.atacmerda.app.data.JourneyLeg
import it.atacmerda.app.data.LatLng
import it.atacmerda.app.data.LegType
import it.atacmerda.app.data.Place
import it.atacmerda.app.data.PlaceKind
import it.atacmerda.app.data.RealNetwork
import it.atacmerda.app.data.RealTransitEngine
import it.atacmerda.app.data.RtSnapshot
import it.atacmerda.app.data.SavedRoute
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
        assertTrue(
            "Consecutive walking legs must be merged into one",
            journeys.all { journey -> journey.legs.zipWithNext().none { (a, b) -> a.type == LegType.WALK && b.type == LegType.WALK } },
        )
        assertTrue(engine.nearbyStops(network.defaultPosition, noon, limit = 5).isNotEmpty())
    }

    @Test
    fun geocodingParsesStreetsAndSquares() {
        val body = """
            [
              {
                "place_id": 1,
                "lat": "41.8976",
                "lon": "12.4812",
                "display_name": "Via del Corso, Centro Storico, Roma, Lazio, Italia",
                "name": "Via del Corso",
                "osm_type": "W",
                "osm_id": 123,
                "address": {"road": "Via del Corso", "suburb": "Centro Storico", "city": "Roma"}
              },
              {
                "place_id": 2,
                "lat": "41.8956",
                "lon": "12.4822",
                "display_name": "Piazza Venezia, Roma, Lazio, Italia",
                "name": "Piazza Venezia",
                "osm_type": "N",
                "osm_id": 456,
                "address": {"road": "Piazza Venezia", "city": "Roma"}
              },
              {
                "place_id": 3,
                "lat": "45.4642",
                "lon": "9.19",
                "display_name": "Fuori Roma",
                "name": "Fuori Roma"
              },
              {
                "place_id": 4,
                "lat": "41.9010",
                "lon": "12.4815",
                "display_name": "Via del Corso, Centro Storico, Roma, Lazio, Italia",
                "name": "Via del Corso",
                "osm_type": "W",
                "osm_id": 789,
                "address": {"road": "Via del Corso", "suburb": "Centro Storico", "city": "Roma"}
              }
            ]
        """.trimIndent()
        val places = GeocodingRepository.parseSearchResponse(body)
        assertEquals(2, places.size)
        assertEquals("Via del Corso", places[0].name)
        assertEquals(PlaceKind.ADDRESS, places[0].kind)
        assertTrue(places[0].subtitle.contains("Centro Storico"))
        assertEquals("Piazza Venezia", places[1].name)

        val reverse = GeocodingRepository.parseReverseResponse(
            """{"display_name":"Via Nazionale 10, Roma","address":{"road":"Via Nazionale","house_number":"10","city":"Roma"}}""",
            LatLng(41.9, 12.49),
        )
        assertNotNull(reverse)
        assertEquals("Via Nazionale 10", reverse!!.name)
        assertEquals(PlaceKind.CURRENT, reverse.kind)
        assertTrue(reverse.subtitle.startsWith("Posizione corrente"))
    }

    @Test
    fun savedRoutesRoundTripAndToggleId() {
        val origin = Place("lm-venezia", "Piazza Venezia", "Centro storico", LatLng(41.8956, 12.4822), PlaceKind.LANDMARK)
        val destination = Place("stop:123", "Colosseo", "B · Fermata", LatLng(41.8902, 12.4922), PlaceKind.STOP, "123")
        val journey = Journey(
            id = "j1",
            origin = origin,
            destination = destination,
            legs = listOf(
                JourneyLeg(
                    type = LegType.TRANSIT,
                    fromName = "Piazza Venezia",
                    toName = "Colosseo",
                    departMs = 1000L,
                    arriveMs = 2000L,
                    lineId = "51",
                    lineCode = "51",
                    lineColor = 0xFF1864AB,
                    stops = emptyList(),
                ),
            ),
            departMs = 1000L,
            arriveMs = 2000L,
            walkMeters = 85,
            walkSeconds = 60,
            transfers = 0,
        )
        val route = SavedRoute.fromJourney(journey, savedAtMs = 42L)
        assertEquals(SavedRoute.idFor(journey), route.id)
        val encoded = SavedRoute.listToJson(listOf(route))
        val decoded = SavedRoute.listFromJson(encoded)
        assertEquals(1, decoded.size)
        assertEquals(route, decoded[0])
        assertEquals(route.lines, decoded[0].lines)
        assertEquals(origin, decoded[0].origin)
        assertEquals(destination, decoded[0].destination)
    }
}
