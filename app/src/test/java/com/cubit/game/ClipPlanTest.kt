package com.betapix.cubit

import org.junit.Assert.assertTrue
import org.junit.Test

class ClipPlanTest {
    @Test fun aLongSolveFitsAShort() {
        val at = ClipPlan.tapFrames(LongArray(400) { it * 2000L })
        assertTrue(at.last() * ClipPlan.FRAME_MS <= 61_000)
    }
}
