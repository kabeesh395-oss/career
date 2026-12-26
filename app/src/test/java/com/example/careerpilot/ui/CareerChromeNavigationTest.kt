package com.example.careerpilot.ui

import com.example.careerpilot.ui.screens.careerAdjacentTab
import com.example.careerpilot.ui.screens.careerToolSearch
import com.example.careerpilot.ui.screens.careerTabShortcuts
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

    @Test fun searchAliasesAndShortcutsAreRealDestinations() {
        assertEquals(listOf("applications"), careerToolSearch("job tracker").map { it.route })
        assertTrue(careerToolSearch(" CV ").any { it.route == "resume" })
        assertTrue(careerToolSearch("definitely not a tool").isEmpty())
        val all = careerToolSearch("").map { it.route }.toSet()
        listOf("dashboard", "resume", "interview", "hub").forEach { route ->
            val shortcuts = careerTabShortcuts(route)
            assertTrue(shortcuts.isNotEmpty())
            assertTrue(shortcuts.all { it.route in all })
        }
    }
}
