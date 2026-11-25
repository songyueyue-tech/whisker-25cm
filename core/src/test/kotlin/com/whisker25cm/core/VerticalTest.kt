package com.whisker25cm.core

import com.whisker25cm.core.metrics.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class VerticalTest {
    @Test fun `empty room scores zero on vertical`() {
        val m = room()
        val r = computeVertical(m, ADULT_PARAMS)
        assertEquals(0.0, r.score, 1e-6)
        assertEquals(0.0, r.roundTripRatio, 1e-6)
    }

    @Test fun `single 850mm cabinet`() {
        val r = computeVertical(oneCabinet(850.0), ADULT_PARAMS)
        assertEquals(18.875, r.score, 1e-3)
        assertEquals(1.0, r.roundTripRatio, 1e-6)
    }

    @Test fun `two adjacent 2m cabinets are not reachable from ground`() {
        val r = computeVertical(twoAdjacentCabinets(), ADULT_PARAMS)
        assertEquals(0.0, r.roundTripRatio, 1e-6)
        assertEquals(0.0, r.aTripMm2, 1e-6)
        assertEquals(0.0, r.score, 1e-6)          // clamp 后
        assertEquals(listOf("cab_1", "cab_2"), r.unreachableHighPlatformIds)
    }

    @Test fun `a single low step reaches nothing but itself`() {
        val r = computeVertical(twoAdjacentCabinets() + stepA(), ADULT_PARAMS)

        // 踏板自己可往返
        assertEquals(setOf("step_a"), r.tripIds)

        // 柜顶不可达 —— 这才是本用例的目的
        assertFalse("cab_1" in r.tripIds)
        assertFalse("cab_2" in r.tripIds)
        assertEquals(listOf("cab_1", "cab_2"), r.unreachableHighPlatformIds)

        // 但 cab_1 落在 Reach_down 里：落差 1400 ≤ 1800，跳得下来、上不去
        // （实现无法直接读到 reachDown，此处只断言结果：不在 trip 内）
        assertTrue(r.roundTripRatio < 0.2)        // 0.18/1.38 ≈ 0.1304 → 触发 −3
    }

    @Test fun `two steps of 600 and 1300 connect both cabinet tops`() {
        val r = computeVertical(twoAdjacentCabinets() + stepA() + stepB(), ADULT_PARAMS)

        assertEquals(setOf("cab_1", "cab_2", "step_a", "step_b"), r.tripIds)
        assertEquals(1.0, r.roundTripRatio, 1e-6)
        assertEquals(1.0, r.networkCohesion, 1e-6)
        assertEquals(23.075, r.score, 1e-3)
        assertTrue(r.unreachableHighPlatformIds.isEmpty())
    }

    @Test fun `a 2m upward jump must not pass the down branch`() {
        val a = platform("a", y = 850.0)
        val b = platform("b", y = 2850.0)
        assertFalse(edgeExists(a, b, ADULT_PARAMS),
            "2m 上跳不能被 down 分支放行")
        assertFalse(edgeExists(b, a, ADULT_PARAMS),
            "2m 下落超过 maxDown 也不应放行")
    }

    @Test fun `unsafe platform is excluded but still flagged`() {
        val r = computeVertical(room() + platform("ac_unit", 875.0).copy(safe = false), ADULT_PARAMS)
        assertEquals(0.0, r.aTotalMm2, 1e-6)          // 不计入面积
        assertTrue("ac_unit" in r.unsafePlatformIds)  // 但要有安全警告
    }

    @Test fun `threshold comparison is stable at exactly 900`() {
        assertTrue(edgeExists(platform("a", 0.0), platform("b", 900.0), ADULT_PARAMS))
        assertFalse(edgeExists(platform("a", 0.0), platform("b", 901.0), ADULT_PARAMS))
    }

    @Test fun verticalTraceForSingleCabinet() {
        val r = computeVertical(oneCabinet(850.0), ADULT_PARAMS)
        assertEquals(600000.0, r.aTotalMm2)
        assertEquals(600000.0, r.aTripMm2)
        assertEquals(1.0, r.roundTripRatio)
        assertEquals(1.0, r.networkCohesion)
        assertEquals(0.024, r.coverageRatio)
        assertEquals(18.875, r.rawScore, 1e-9)
    }

    @Test fun downwardEdgeOnlyFromCabinetToSingleStep() {
        val cabinet = twoAdjacentCabinets().platforms.first()
        assertTrue(edgeExists(cabinet, stepA(), ADULT_PARAMS))
        assertFalse(edgeExists(stepA(), cabinet, ADULT_PARAMS))
    }

    @Test fun separateReachableIslandsHaveAreaWeightedCohesion() {
        val island = Platform("island", rectangle(4400.0,4200.0,600.0,500.0), 850.0)
        val r = computeVertical(oneCabinet(850.0) + island, ADULT_PARAMS)
        assertEquals(1.0, r.roundTripRatio)
        assertEquals(2.0 / 3.0, r.networkCohesion, 1e-9)
    }
}
