package com.example.careerpilot.ui

import kotlin.math.abs

/** Hysteresis prevents tiny incidental scrolls from repeatedly resizing the chrome. */
internal class CareerChromeScroll(private val thresholdPx: Float) {
    private var accumulated = 0f
    private var compact = false
    init { require(thresholdPx > 0f && thresholdPx.isFinite()) }

    fun update(consumedY: Float): Boolean {
        if (!consumedY.isFinite() || consumedY == 0f) return compact
        if ((consumedY < 0) != (accumulated < 0)) accumulated = 0f
        accumulated += consumedY
        if (abs(accumulated) >= thresholdPx) {
            compact = accumulated < 0
            accumulated = 0f
        }
        return compact
    }
}
