package com.example.careerpilot.ui

import com.example.careerpilot.ui.screens.careerAdjacentTab
import com.example.careerpilot.ui.screens.careerToolSearch
import com.example.careerpilot.ui.screens.careerDrawerRoutes
import com.example.careerpilot.ui.screens.careerHubRoutes
import com.example.careerpilot.ui.screens.careerTools
import com.example.careerpilot.ui.screens.destinations
import org.junit.Assert.*
import org.junit.Test

class CareerChromeNavigationTest {
    @Test fun chromeRespondsToConsumedScrollWithHysteresis() {
        val chrome = CareerChromeScroll(24f)
        assertFalse(chrome.update(-10f))
        assertFalse(chrome.update(4f))
        assertFalse(chrome.update(-15f))
        assertTrue(chrome.update(-10f))
        assertTrue(chrome.update(0f))
        assertTrue(chrome.update(12f))
        assertTrue(chrome.update(Float.NaN))
        assertFalse(chrome.update(12f))
    }

    @Test fun adjacentTabsNeverWrapOrRouteToAnUnknownDestination() {
        assertEquals("resume", careerAdjacentTab("dashboard", 1))
        assertEquals("dashboard", careerAdjacentTab("resume", -1))
        assertEquals("hub", careerAdjacentTab("interview", 1))
        assertNull(careerAdjacentTab("dashboard", -1))
        assertNull(careerAdjacentTab("hub", 1))
        assertNull(careerAdjacentTab("not-a-route", 1))
        assertNull(careerAdjacentTab("dashboard", 3))
    }

    @Test fun destinationsHaveOneCanonicalHomeAndSearchRequiresInput() {
        assertEquals(listOf("applications"), careerToolSearch("job tracker").map { it.route })
        assertTrue(careerToolSearch(" CV ").any { it.route == "resume" })
        assertTrue(careerToolSearch("definitely not a tool").isEmpty())
        assertTrue(careerToolSearch("").isEmpty())
        val surfaces = destinations.map { it.route } + careerDrawerRoutes + careerHubRoutes + listOf("profile")
        assertEquals(surfaces.size, surfaces.toSet().size)
        assertEquals(careerTools.map { it.route }.toSet(), surfaces.toSet())
    }
}
