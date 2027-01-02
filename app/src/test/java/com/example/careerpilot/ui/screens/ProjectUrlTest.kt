package com.example.careerpilot.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ProjectUrlTest {
    @Test
    fun normalizesWebUrlsAndRejectsUnsupportedSchemes() {
        assertEquals(
            "https://github.com/kabeesh395-oss/career",
            normalizeProjectUrl(" github.com/kabeesh395-oss/career ")
        )
        assertEquals(
            "http://example.com/demo",
            normalizeProjectUrl("http://example.com/demo")
        )
        assertEquals(
            "HTTPS://example.com/demo",
            normalizeProjectUrl("HTTPS://example.com/demo")
        )
        assertNull(normalizeProjectUrl("javascript:alert(1)"))
        assertNull(normalizeProjectUrl("not a url"))
    }
}
