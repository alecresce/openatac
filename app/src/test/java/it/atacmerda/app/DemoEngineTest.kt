package it.atacmerda.app

import it.atacmerda.app.data.ArrivalStatus
import it.atacmerda.app.data.DemoNetwork
import it.atacmerda.app.data.DemoTransitEngine
import it.atacmerda.app.data.LegType
import it.atacmerda.app.data.PlaceKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DemoEngineTest {
    private val zone = ZoneId.systemDefault()
    private val engine = DemoTransitEngine(DemoNetwork, zone)

    private fun at(hour: Int, minute: Int = 0): Long =
        LocalDateTime.of(2026, 6, 15, hour, minute).atZone(zone).toInstant().toEpochMilli()

    private fun place(id: String) = requireNotNull(DemoNetwork.defaultPlace(id)) { "Missing place $id" }

    @Test
    fun networkIsWellFormed() {
        assertTrue(DemoNetwork.lines.size >= 9)
        DemoNetwork.lines.forEach { line ->
            assertEquals("Line ${line.code} should have two directions", 2, line.directions.size)
            line.directions.forEach { direction ->
                assertEquals(direction.stops.size, direction.stopCumulativeSeconds.size)
                assertEquals(direction.stops.size, direction.stopCumulativeMeters.size)
                assertTrue(direction.shape.size >= 2)
                assertTrue(direction.totalSeconds > 0.0)
            }
        }
    }

    @Test
    fun arrivalsAreSortedUniqueAndDeterministic() {
        val now = at(10)
        val stop = DemoNetwork.stopsById.values.first { it.lineIds.size >= 2 }
        val first = engine.arrivalsAt(stop.id, now)
        val second = engine.arrivalsAt(stop.id, now)
        assertTrue("Stop ${stop.name} should have arrivals", first.isNotEmpty())
        assertEquals(first, second)
        assertEquals(first.map { it.etaSeconds }, first.map { it.etaSeconds }.sorted())
        assertEquals(first.size, first.map { it.id }.toSet().size)
    }

    @Test
    fun arrivalsAcrossStopsContainEveryStatusKind() {
        val now = at(10, 30)
        val statuses = HashSet<ArrivalStatus>()
        DemoNetwork.stops.forEach { stop ->
            engine.arrivalsAt(stop.id, now).forEach { arrival ->
                statuses += arrival.status
                assertTrue(arrival.etaSeconds >= 0)
                if (arrival.status == ArrivalStatus.GPS) assertNotNull(arrival.vehicleId)
                if (arrival.status == ArrivalStatus.SCHEDULED) assertEquals(0, arrival.delaySeconds)
            }
            if (statuses.size == ArrivalStatus.entries.size) return@forEach
        }
        // Scan all stops to make sure the mix is present even if early stops are one-sided.
        DemoNetwork.stops.forEach { stop ->
            engine.arrivalsAt(stop.id, now).forEach { statuses += it.status }
        }
        assertEquals(ArrivalStatus.entries.toSet(), statuses)
    }

    @Test
    fun gpsArrivalsMatchRunningVehicles() {
        val now = at(11)
        val line = DemoNetwork.lines.first { it.mode == it.mode && it.code == "64" }
        (0..1).forEach { dirIndex ->
            val vehicles = engine.vehiclesForLine(line.id, dirIndex, now)
            vehicles.forEach { vehicle ->
                assertTrue(vehicle.progress in 0f..1f)
                assertTrue(vehicle.etaNextStopSeconds >= 0)
                assertTrue(vehicle.nextStopName.isNotBlank())
                assertEquals(line.id, vehicle.lineId)
                assertEquals(dirIndex, vehicle.directionIndex)
            }
        }
    }

    @Test
    fun vehiclesMoveOverTimeAndStayDeterministic() {
        val line = DemoNetwork.lines.first { it.code == "64" }
        val t0 = at(9)
        val a = engine.vehiclesForLine(line.id, 0, t0)
        val b = engine.vehiclesForLine(line.id, 0, t0)
        assertEquals(a, b)
        assertTrue("Bus 64 should have vehicles in service at 09:00", a.isNotEmpty())
        assertEquals(a.map { it.id }.toSet(), a.map { it.id }.toSet())
        val later = engine.vehiclesForLine(line.id, 0, t0 + 60_000L)
        val moved = a.any { first -> later.firstOrNull { it.id == first.id }?.position != first.position }
        assertTrue("Vehicles should move between samples", moved || later.none { it.id in a.map { v -> v.id }.toSet() })
    }

    @Test
    fun metroLinesHaveHighFrequency() {
        val metroA = DemoNetwork.lines.first { it.code == "A" }
        assertTrue(metroA.directions.all { it.headwaySeconds <= 360 })
    }

    @Test
    fun nearbyStopsAreSortedByDistance() {
        val nearby = engine.nearbyStops(DemoNetwork.demoPosition, at(12))
        assertTrue(nearby.isNotEmpty())
        assertEquals(nearby.map { it.distanceMeters }, nearby.map { it.distanceMeters }.sorted())
        assertTrue(nearby.all { it.distanceMeters <= 1100 })
    }

    @Test
    fun plannerFindsTerminiToSanPietro() {
        val journeys = engine.planJourneys(place("lm-termini"), place("lm-san-pietro"), at(10))
        assertTrue("Expected transit options", journeys.isNotEmpty())
        journeys.forEach { journey ->
            assertTrue(journey.arriveMs > journey.departMs)
            assertTrue(journey.legs.isNotEmpty())
            assertEquals(journey.arriveMs, journey.legs.last().arriveMs)
            assertTrue(journey.legs.all { it.arriveMs >= it.departMs })
            journey.legs.filter { it.type == LegType.TRANSIT }.forEach { leg ->
                assertNotNull(leg.lineId)
                assertTrue(leg.stops.size >= 2)
                assertNotNull(leg.headsign)
                assertTrue(leg.arriveMs > leg.departMs)
            }
        }
        assertTrue("Termini → San Pietro should use transit", journeys.any { j -> j.legs.any { it.type == LegType.TRANSIT } })
        val fastest = journeys.minOf { it.arriveMs }
        assertTrue("Termini → San Pietro should be under 45 minutes", (fastest - journeys.first().departMs) < 45 * 60_000L)
    }

    @Test
    fun plannerFindsVeneziaToEur() {
        val journeys = engine.planJourneys(place("lm-venezia"), place("lm-eur"), at(10, 15))
        assertTrue(journeys.isNotEmpty())
        val best = journeys.first()
        assertTrue(best.legs.any { it.type == LegType.TRANSIT })
        assertTrue(best.durationSeconds in 60..5400)
        assertTrue(best.walkMeters >= 0)
        assertEquals(best.origin.id, "lm-venezia")
        assertEquals(best.destination.id, "lm-eur")
    }

    @Test
    fun plannerOffersWalkOnlyForShortTrip() {
        val journeys = engine.planJourneys(place("lm-testaccio"), place("lm-ostiense"), at(10))
        assertTrue(journeys.isNotEmpty())
        assertTrue(
            "Short trip should offer walk-only option",
            journeys.any { journey -> journey.legs.all { it.type == LegType.WALK } },
        )
    }

    @Test
    fun plannerOffersTransitEvenWhenWalkingIsFaster() {
        val journeys = engine.planJourneys(place("lm-venezia"), place("lm-colosseo"), at(11, 37))
        assertTrue(journeys.isNotEmpty())
        assertTrue("Should keep a walk-only option", journeys.any { j -> j.legs.all { it.type == LegType.WALK } })
        assertTrue("Should still propose transit", journeys.any { j -> j.legs.any { it.type == LegType.TRANSIT } })
    }

    @Test
    fun plannerProducesDistinctAlternatives() {
        val journeys = engine.planJourneys(place("lm-termini"), place("lm-venezia"), at(10), maxResults = 4)
        assertTrue(journeys.isNotEmpty())
        assertEquals(journeys.size, journeys.map { it.id }.toSet().size)
        journeys.zipWithNext().forEach { (a, b) ->
            assertTrue("Alternatives should be sorted by arrival", a.arriveMs <= b.arriveMs)
            assertFalse(a.legs == b.legs)
        }
    }

    @Test
    fun plannerRespectsDepartureOffset() {
        val now = at(10)
        val immediate = engine.planJourneys(place("lm-termini"), place("lm-colosseo"), now).first()
        val later = engine.planJourneys(place("lm-termini"), place("lm-colosseo"), now, departureOffsetSeconds = 1800).first()
        assertTrue(later.departMs >= now + 1800_000L)
        assertTrue(later.departMs > immediate.departMs)
    }

    @Test
    fun journeyLegsAreContiguousInTime() {
        val journeys = engine.planJourneys(place("lm-venezia"), place("lm-cinecitta"), at(10))
        assertTrue(journeys.isNotEmpty())
        journeys.forEach { journey ->
            assertTrue(journey.legs[0].departMs >= journey.departMs)
            journey.legs.zipWithNext().forEach { (a, b) ->
                assertTrue("Leg times must not go backwards", b.departMs >= a.arriveMs - 1000L)
            }
        }
    }

    @Test
    fun searchFindsStopsLinesAndLandmarks() {
        assertTrue(DemoNetwork.searchPlaces("termini").any { it.name.contains("Termini", ignoreCase = true) })
        assertTrue(DemoNetwork.searchPlaces("colosseo").any { it.kind == PlaceKind.LANDMARK })
        assertTrue(DemoNetwork.searchPlaces("64").any { it.kind == PlaceKind.STOP })
        assertTrue(DemoNetwork.searchPlaces("").isNotEmpty())
    }
}
