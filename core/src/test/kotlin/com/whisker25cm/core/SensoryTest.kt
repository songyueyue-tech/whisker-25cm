package com.whisker25cm.core

import com.whisker25cm.core.metrics.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class SensoryTest {
    @Test fun calibratedNoiseRadiusPropagatesToIssueAndDimension() {
        val m = room().copy(resources = listOf(resource(ResourceType.REST, 0.0, 0.0)),
            sources = listOf(SourcePoint(SourceType.NOISE, "washer", Vec2(500.0, 0.0), Evidence.E1_MEASURED)))
        val result = computeSensory(m, ADULT_PARAMS.copy(evidence = Evidence.E2_OBSERVED))
        assertEquals(Evidence.E2_OBSERVED, result.evidence)
        assertEquals(Evidence.E2_OBSERVED, result.issues.single().evidence)
    }
    private fun check(vararg types: ResourceType): DimensionResult {
        val m = room().copy(resources = types.map { resource(it,1000.0,1000.0) },
            sources = listOf(SourcePoint(SourceType.NOISE,"washer",Vec2(1500.0,1000.0),Evidence.E1_MEASURED)))
        return computeSensory(m, ADULT_PARAMS)
    }
    @Test fun oneNest() {
        val r = check(ResourceType.REST)
        assertEquals(12.0, r.score.unwrap())
        assertEquals(1, r.issues.count { "washer" in it.text })
    }
    @Test fun nestAndBowl() { assertEquals(10.5, check(ResourceType.REST,ResourceType.FOOD).score.unwrap()) }
    @Test fun cappedDeductionPreservesEveryIssue() {
        val r = check(*ResourceType.entries.toTypedArray())
        assertEquals(9.0,r.score.unwrap())
        assertEquals(4,r.issues.size)
    }
    @Test fun unmarkedNoise() { assertNull(computeSensory(room(),ADULT_PARAMS).score) }
}
