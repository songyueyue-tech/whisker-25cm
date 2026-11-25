package com.whisker25cm.core

import com.whisker25cm.core.metrics.*
import com.whisker25cm.core.model.*
import com.whisker25cm.core.report.*
import kotlin.test.*

class QuestionsTest {
    @Test fun `E1 measurement plus E3 default yields E3 conclusion`() {
        val a = sillAnswer(modelWithSill(875.0, Evidence.E1_MEASURED), ADULT_PARAMS)
        assertEquals(Evidence.E3_DEFAULT, a.evidence)
        assertEquals("按当前参数，预计可往返", a.text)      // 不是"能往返"
        assertNotNull(a.observationTask)
    }

    @Test fun `unknown sill yields E4 and never a yes-no answer`() {
        val a = sillAnswer(room(), ADULT_PARAMS)
        assertEquals(Evidence.E4_UNKNOWN, a.evidence)
        assertEquals("待观察", a.text)
        assertNotNull(a.observationTask)
    }

    /** 窗台已标注、但高度还没量：不能被判成"不能往返" */
    @Test fun `marked but unmeasured sill yields E4 not a negative answer`() {
        val a = sillAnswer(
            modelWithSill(yMm = 0.0, evidence = Evidence.E4_UNKNOWN), ADULT_PARAMS
        )
        assertEquals(Evidence.E4_UNKNOWN, a.evidence)
        assertEquals("待观察", a.text)
        assertFalse(a.text.contains("不能"))
        assertNotNull(a.observationTask)
    }

    /** 校准后的阈值可以把结论抬到 E2，文案也随之变得确定 */
    @Test fun `calibrated jump params raise the conclusion to E2`() {
        val calibrated = ADULT_PARAMS.copy(evidence = Evidence.E2_OBSERVED)
        val a = sillAnswer(modelWithSill(875.0, Evidence.E1_MEASURED), calibrated)
        assertEquals(Evidence.E2_OBSERVED, a.evidence)
        assertEquals("能往返", a.text)
        assertNull(a.observationTask)
    }

    private fun sillAnswer(model: RoomModel, params: JumpParams) =
        q1WindowRoundTrip(model, computeVertical(model, params), params)

    private fun route(vararg points: Pair<String, Double>) = points.map {
        RouteNode(it.first, it.second, Evidence.E1_MEASURED)
    }

    @Test fun maximumStepAlongActualRoute() {
        val a = q2MaxSingleStep(route("ground" to 0.0, "stool" to 450.0,
            "step" to 900.0, "sill" to 1650.0), ADULT_PARAMS)
        assertTrue("750" in a.text && "step" in a.text && "sill" in a.text)
    }

    @Test fun routeWithOnlyGroundNeedsObservation() {
        val a = q2MaxSingleStep(route("ground" to 0.0), ADULT_PARAMS)
        assertEquals(Evidence.E4_UNKNOWN, a.evidence)
        assertEquals("待观察", a.text)
        assertNotNull(a.observationTask)
    }

    @Test fun riseOverThresholdAndLegalDescentUseDifferentLimits() {
        val a = q2MaxSingleStep(route("ground" to 0.0, "sill" to 920.0), ADULT_PARAMS)
        assertTrue("失败" in a.text)
        val b = q2MaxSingleStep(route("ground" to 0.0, "step" to 600.0,
            "sill" to 1200.0, "ground" to 0.0), ADULT_PARAMS)
        assertTrue("1200" in b.text && "失败" !in b.text)
    }
}
