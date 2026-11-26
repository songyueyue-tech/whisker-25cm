package com.whisker25cm.core

import com.whisker25cm.core.report.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class PrescriptionTest {
    private val bathDoor = Door(Vec2(2000.0,1000.0),700.0)
    private val bath = Zone("bath", rectangle(2000.0,0.0,2000.0,2000.0),listOf(bathDoor))
    private val living = Zone("living",rectangle(0.0,0.0,2000.0,2000.0),listOf(bathDoor))
    private val m = room().copy(zones=listOf(living,bath), resources=listOf(resource(ResourceType.LITTER,200.0,200.0)))
    private val p = Prescription.MoveResource(ResourceType.LITTER,Vec2(3000.0,1000.0),"bath")
    @Test fun openDoor() {
        assertTrue(validatePrescription(m,p).isEmpty())
        assertEquals("bath", applyPrescription(m,p).resources.single().zoneId)
        assertEquals("living",m.resources.single().zoneId)
    }
    @Test fun closedDoor() {
        val closed = m.copy(zones=listOf(living,bath.copy(doors=listOf(bathDoor.copy(normallyOpen=false)))))
        assertEquals(listOf(PrescriptionBlocker.ClosedDoor("bath")),validatePrescription(closed,p))
        assertFailsWith<IllegalArgumentException> { applyPrescription(closed,p) }
    }
    @Test fun bed() {
        val bed = Platform("bed",rectangle(2500.0,500.0,800.0,1000.0),450.0)
        assertEquals(listOf(PrescriptionBlocker.OverlapsPlatform("bed")),validatePrescription(m + bed,p))
    }
    @Test fun outside() {
        assertEquals(listOf(PrescriptionBlocker.OutOfRoom),validatePrescription(m,p.copy(to=Vec2(5000.0,1000.0))))
    }
    @Test fun addFurnitureAndShelter() {
        val step = Platform("step",rectangle(400.0,400.0,500.0,300.0),350.0)
        val updated = applyPrescription(m,Prescription.AddPlatform(step))
        assertEquals(listOf(step),updated.platforms)
        val nook = refuge().copy(pos=Vec2(1500.0,500.0),zoneId="living")
        assertEquals(listOf(nook),applyPrescription(updated,Prescription.AddRefuge(nook)).refuges)
    }
    @Test fun moveOneOfTwoLitterBoxes() {
        val second = resource(ResourceType.LITTER,400.0,250.0)
        val pair = m.copy(resources=m.resources + second)
        val after = applyPrescription(pair,p.copy(from=second.pos))
        assertEquals(m.resources.single(),after.resources.first())
        assertEquals(p.to,after.resources.last().pos)
    }
}
