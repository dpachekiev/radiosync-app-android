package com.example.audiosyncapp.playback

import androidx.media3.common.C
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveEdgeResolverTest {

    @Test
    fun seekPositionForDelay_mapsBehindLiveEdge() {
        val edge = 10_000L
        assertEquals(5_000L, LiveEdgeResolver.seekPositionForDelay(5_000L, edge))
    }

    @Test
    fun seekPositionForDelay_returnsNullWhenEdgeUnset() {
        assertNull(LiveEdgeResolver.seekPositionForDelay(100L, C.TIME_UNSET))
    }

    @Test
    fun clampDelayRequest_respectsMaxDelay() {
        assertEquals(8_000L, LiveEdgeResolver.clampDelayRequest(12_000L, 8_000L))
    }

    @Test
    fun clampDelayRequest_whenEdgeUnset_coercesNonNegative() {
        assertEquals(0L, LiveEdgeResolver.clampDelayRequest(0L, C.TIME_UNSET))
        assertEquals(100L, LiveEdgeResolver.clampDelayRequest(100L, C.TIME_UNSET))
    }
}
