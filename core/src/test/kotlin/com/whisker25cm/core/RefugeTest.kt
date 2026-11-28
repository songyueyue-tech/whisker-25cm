package com.whisker25cm.core

import com.whisker25cm.core.metrics.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class RefugeTest {
    @Test fun unknownShelterEvidenceStillAllowsScoring() {
        val m = storeRoom().copy(refuges = listOf(refuge().copy(evidence = Evidence.E4_UNKNOWN)))
        val result = computeRefuge(m, ADULT_PARAMS)
        assertEquals(Evidence.E4_UNKNOWN, result.evidence)
        assertEquals(11.0, result.score.unwrap())
    }
    @Test fun oneSmallStoreRoom() { assertEquals(11.0, computeRefuge(storeRoom(), ADULT_PARAMS).score.unwrap()) }
    @Test fun uncheckedInventory() {
        val r = computeRefuge(room(), ADULT_PARAMS)
        assertNull(r.score)
        assertEquals(Evidence.E4_UNKNOWN, r.evidence)
    }
    @Test fun checkedEmptyInventory() {
        val r = computeRefuge(room().copy(refugesChecked = true), ADULT_PARAMS)
        assertEquals(0.0, r.score.unwrap())
        assertNotEquals(Evidence.E4_UNKNOWN, r.evidence)
    }
    @Test fun closedDoorAndOpenCorner() {
        val z = storeRoom().zones.single()
        assertEquals(0, escapeCount(refuge(), storeRoom().copy(zones = listOf(z.copy(
            doors = listOf(z.doors.single().copy(normallyOpen = false)))))))
        assertFalse(isRefuge(openCorner()))
    }
}
