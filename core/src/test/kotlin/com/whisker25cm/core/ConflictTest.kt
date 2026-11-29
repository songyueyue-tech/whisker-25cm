package com.whisker25cm.core

import com.whisker25cm.core.metrics.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class ConflictTest {
    private fun result(z: Double?, enclosed: Boolean = true, wall: Boolean = false): DimensionResult {
        val refuges = if (z == null) emptyList() else listOf(refuge().copy(
            pos=Vec2(1000.0,z), zoneId=if (wall) "upper" else "open", hasCeiling=enclosed,
            sightOcclusion=if (enclosed) 0.6 else 0.0))
        return computeConflict(mWithHotPath(wall), straightPath(4000.0), refuges, ADULT_PARAMS)
    }
    @Test fun shelterProtectsOnlySegmentsWithinWalkingDistance() {
        val r = result(2200.0)
        assertEquals(4.0, r.score.unwrap(), 1e-6, r.issues.joinToString { it.text })
        assertEquals(2, r.issues.size)
        assertEquals(1200.0, r.exposedLengthMm)
    }
    @Test fun nearbyShelterProtectsEveryHotSegment() {
        val r = result(1550.0)
        assertEquals(10.0, r.score.unwrap(), 1e-6, r.issues.joinToString { it.text })
        assertTrue(r.issues.isEmpty())
        assertEquals(0.0, r.exposedLengthMm)
    }
    @Test fun absent() { assertEquals(0.0, result(null).score.unwrap(), 1e-6) }
    @Test fun beyondBudget() { assertEquals(0.0, result(2600.0).score.unwrap(), 1e-6) }
    @Test fun openCorner() { assertEquals(0.0, result(1500.0, enclosed=false).score.unwrap(), 1e-6) }
    @Test fun detourThroughDistantDoor() {
        assertEquals(0.0, result(2400.0, wall=true).score.unwrap(), 1e-6)
    }
}
