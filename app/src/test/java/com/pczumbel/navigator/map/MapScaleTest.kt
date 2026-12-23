package com.pczumbel.navigator.map

import org.junit.Assert.assertEquals
import org.junit.Test

class MapScaleTest {

    @Test fun roundsDownForTheRuler() {
        assertEquals(200.0, roundDistanceWithin(499.0), 0.0)
        assertEquals(500.0, roundDistanceWithin(500.0), 0.0)
        assertEquals(1000.0, roundDistanceWithin(1999.0), 0.0)
        assertEquals(1.0, roundDistanceWithin(0.3), 0.0)
    }

    @Test fun roundsUpForTheRings() {
        assertEquals(200.0, roundDistanceFrom(101.0), 0.0)
        assertEquals(500.0, roundDistanceFrom(201.0), 0.0)
        assertEquals(1000.0, roundDistanceFrom(501.0), 0.0)
        assertEquals(100.0, roundDistanceFrom(100.0), 0.0)
    }

    @Test fun labels() {
        assertEquals("200 m", roundDistanceLabel(200.0))
        assertEquals("5 km", roundDistanceLabel(5000.0))
    }

    @Test fun zoomSurvivesTheTripThroughGroundResolution() {
        listOf(7.0, 13.4, 18.0).forEach {
            assertEquals(it, zoomForMetresPerPixel(metresPerPixel(0.0, it)), 1e-3)
        }
    }
}
