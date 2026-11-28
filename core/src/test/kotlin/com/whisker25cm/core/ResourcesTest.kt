package com.whisker25cm.core

import com.whisker25cm.core.metrics.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class ResourcesTest {
    @Test fun nearestMeasuredDistanceAndThresholdAppearEvenWhenSufficient() {
        val distant = resource(ResourceType.LITTER, 5000.0, 5000.0)
        val r = computeResources(base.copy(resources = listOf(food, distant, litter)), ADULT_PARAMS)
        val issue = r.issues.single { it.text.startsWith("食砂距离") }
        assertTrue("2010" in issue.text && "1500" in issue.text)
        assertEquals(0.0, issue.deduction)
        assertEquals(Evidence.E3_DEFAULT, r.evidence)
        assertEquals(14.0, r.score.unwrap())
    }
    private val food = resource(ResourceType.FOOD, 1000.0, 1000.0)
    private val litter = resource(ResourceType.LITTER, 1200.0, 3000.0)
    private val base = room().copy(resources = listOf(food, litter))
    private fun score(m: RoomModel) = computeResources(m, ADULT_PARAMS).score.unwrap()

    @Test fun sameRoom() { assertEquals(14.0, score(base)) }
    @Test fun nearbyWater() {
        assertEquals(11.0, score(base.copy(resources = base.resources + resource(ResourceType.WATER,1000.0,1600.0))))
    }
    private fun multi(count: Int) = base.copy(resources = listOf(food, litter.copy(zoneId = "bath")),
        cat = base.cat.copy(count = count))
    @Test fun twoCatsOneBox() { assertEquals(16.0, score(multi(2))) }
    @Test fun threeCatsOneBox() { assertEquals(12.0, score(multi(3))) }
    @Test fun emptyInventoryNeedsObservation() { assertNull(computeResources(room(), ADULT_PARAMS).score) }
}
