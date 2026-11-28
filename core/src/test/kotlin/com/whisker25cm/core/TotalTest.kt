package com.whisker25cm.core

import com.whisker25cm.core.metrics.*
import com.whisker25cm.core.model.*
import com.whisker25cm.core.report.*
import kotlin.test.*

class TotalTest {
    private fun total(d2: Double = 20.0, d3: Double? = 20.0): TotalResult {
        fun dim(value: Double?) = DimensionResult(value, if (value == null) Evidence.E4_UNKNOWN else Evidence.E1_MEASURED)
        val vertical = computeVertical(room(), ADULT_PARAMS).copy(score=25.0)
        return aggregate(vertical, dim(d2), dim(d3), dim(20.0), dim(15.0))
    }
    @Test fun full() {
        assertEquals(TotalResult(100.0,100.0,100.0,true,emptyList(),Grade.A),total())
    }
    @Test fun missingRefuge() {
        assertEquals(TotalResult(null,80.0,80.0,false,listOf("藏身与逃逸"),null), total(d3=null))
    }
    @Test fun clampBeforeSum() { assertEquals(100.0,total(d2=25.0).total) }
    @Test fun roundedBoundaries() {
        assertEquals(Grade.A,gradeOf(85.0))
        assertEquals(Grade.B,gradeOf(84.9))
        assertEquals(Grade.C,gradeOf(55.0))
        assertEquals(Grade.D,gradeOf(54.9))
    }
}
