package com.whisker25cm.core

import com.whisker25cm.core.metrics.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class ClearanceTest {
    @Test fun decorativeShelfDoesNotCostClearanceOrSafetyPoints() {
        val decor = platform("decor", 1200.0).copy(walkable = false, safe = false, clearanceMm = 100.0)
        val r = computeVertical(oneCabinet(850.0) + decor, ADULT_PARAMS)
        assertTrue(r.unsafePlatformIds.isEmpty() && r.clearanceBlockedIds.isEmpty())
        assertEquals(18.875, r.score, 1e-6)
    }
    private fun score(m: RoomModel) = computeVertical(m, ADULT_PARAMS)
    @Test fun scoredButExcluded() {
        val r = score(oneCabinet(850.0) + platform("hob",850.0).copy(clearanceMm = 180.0))
        assertEquals(listOf("hob"), r.clearanceBlockedIds)
        assertEquals(600000.0, r.aTotalMm2)
        assertFalse("hob" in r.tripIds)
        assertEquals(16.875, r.score, 1e-6)
    }
    @Test fun unmeasured() {
        val r = score(oneCabinet(850.0))
        assertTrue(r.clearanceBlockedIds.isEmpty())
        assertEquals(listOf("cab_1"), r.unverifiedClearanceIds)
        assertEquals(18.875, r.score, 1e-6)
        assertEquals(Evidence.E3_DEFAULT, r.evidence)
    }
    @Test fun allBlocked() {
        val r = score(oneCabinet(850.0,120.0))
        assertEquals(0.0,r.score)
        assertEquals(listOf("cab_1"),r.clearanceBlockedIds)
    }
    @Test fun cappedAtFour() {
        val blocked = List(3) { platform("hob$it",850.0).copy(clearanceMm=180.0) }
        assertEquals(14.875, score(room(oneCabinet(850.0).platforms + blocked)).score, 1e-6)
    }
    @Test fun groundIsVirtual() {
        assertFailsWith<IllegalArgumentException> { score(room() + platform("ground",0.0)) }
    }
}
