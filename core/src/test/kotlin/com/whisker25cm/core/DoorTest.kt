package com.whisker25cm.core

import com.whisker25cm.core.report.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class DoorTest {
    private val crossing = wardrobeDoor().copy(closedDirDeg = 350.0, openDirDeg = 80.0)

    @Test fun crossingZeroWithoutObstacles() {
        val r = doorOpening(crossing, modelWithoutObstacles())
        assertEquals(90.0, r.clearOpeningDeg, 1e-6)
        assertEquals(DoorStatus.FULL, r.status)
    }

    @Test fun crossingZeroHitsNestAtThirtyDegrees() {
        val nest = resource(ResourceType.REST, 2281.9, 702.6)
        val r = doorOpening(crossing, room().copy(resources = listOf(nest)))
        assertEquals(30.0, r.clearOpeningDeg, 0.5)
        assertEquals(DoorStatus.BLOCKED, r.status)
    }

    @Test fun contactAfterFullOpeningKeepsEvidenceButClearsBlockerId() {
        val door = wardrobeDoor().copy(openDirDeg = 120.0)
        val nest = resource(ResourceType.REST, 2000.0, 900.0).copy(evidence = Evidence.E4_UNKNOWN)
        val r = doorOpening(door, room().copy(resources = listOf(nest)))
        assertEquals(DoorStatus.FULL, r.status)
        assertNull(r.blockerId)
        assertEquals(Evidence.E4_UNKNOWN, r.evidence)
    }
    private fun withStep(x: Double, z: Double) = doorOpening(wardrobeDoor(), modelWithStepAt(Vec2(x,z)))
    @Test fun full() {
        val r = doorOpening(wardrobeDoor(),modelWithoutObstacles())
        assertEquals(90.0,r.clearOpeningDeg,1e-6)
        assertEquals(DoorStatus.FULL,r.status)
        assertNull(r.blockerId)
    }
    @Test fun tight() {
        val r = withStep(2450.0,1158.0)
        assertEquals(DoorStatus.TIGHT,r.status)
        assertEquals(67.38,r.clearOpeningDeg,0.01)
        assertEquals("step_1",r.blockerId)
    }
    @Test fun blocked() {
        val r = withStep(2200.0,800.0)
        assertEquals(DoorStatus.BLOCKED,r.status)
        assertEquals(6.48,r.clearOpeningDeg,0.01)
        assertEquals("step_1",r.blockerId)
    }
    @Test fun upOver() {
        val r = doorOpening(wardrobeDoor().copy(side=SwingSide.UP_OVER),modelWithStepAt(Vec2(2200.0,800.0)))
        assertEquals(DoorStatus.NOT_APPLICABLE,r.status)
        assertNull(r.blockerId)
    }
    @Test fun outsideRadius() {
        val r = withStep(2000.0,1250.0)
        assertEquals(DoorStatus.FULL,r.status)
        assertNull(r.blockerId)
    }
}
