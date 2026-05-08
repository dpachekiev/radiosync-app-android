package com.example.audiosyncapp.playback

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LiveWindowNavigatorTest {

    private fun policy(
        defaultMs: Long = 5000L,
        lowerRaw: Long = 0L,
    ): LiveWindowNavigator.Policy {
        val min = lowerRaw + LiveWindowNavigator.MARGIN_MS
        return LiveWindowNavigator.Policy(
            defaultPositionMs = defaultMs,
            lowerBoundRawMs = lowerRaw,
            minAllowedPositionMs = min,
            maxAllowedPositionMs = defaultMs,
        )
    }

    @Test
    fun plusDisabledNearDefault() {
        val p = policy(defaultMs = 5000L)
        assertFalse(LiveWindowNavigator.shouldEnablePlus(4750L, p))
        assertTrue(LiveWindowNavigator.shouldEnablePlus(4700L, p))
    }

    @Test
    fun minusDisabledAtMinAllowed() {
        val p = policy(defaultMs = 5000L, lowerRaw = 1000L)
        assertFalse(LiveWindowNavigator.shouldEnableMinus(1250L, p))
        assertTrue(LiveWindowNavigator.shouldEnableMinus(1300L, p))
    }

    @Test
    fun clampRespectsBounds() {
        val p = policy(defaultMs = 3000L, lowerRaw = 0L)
        assertTrue(p.clampPosition(5000L) <= 3000L)
        assertTrue(p.clampPosition(0L) >= p.minAllowedPositionMs)
    }
}
