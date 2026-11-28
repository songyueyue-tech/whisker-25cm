package com.whisker25cm.core

import com.whisker25cm.core.geom.*
import com.whisker25cm.core.model.Vec2
import kotlin.test.*

class PolygonTest {
    @Test fun overlapRequiresSharedInterior() {
        val bar = rectangle(0.0, 0.0, 100.0, 10.0)
        assertTrue(interiorsOverlap(bar, bar.reversed()))
        assertTrue(interiorsOverlap(bar, rectangle(50.0, -20.0, 10.0, 50.0)))
        assertFalse(interiorsOverlap(bar, rectangle(100.0, 10.0, 20.0, 20.0)))
    }
    private val lShape = listOf(Vec2(0.0,0.0), Vec2(800.0,0.0), Vec2(800.0,200.0),
        Vec2(200.0,200.0), Vec2(200.0,800.0), Vec2(0.0,800.0))

    @Test fun concaveAreaIsIndependentOfWinding() {
        assertEquals(280000.0, area(lShape))
        assertEquals(280000.0, area(lShape.reversed()))
    }

    @Test fun boundaryInsideAndNotchOutside() {
        assertTrue(contains(lShape, Vec2(200.0,400.0)))
        assertTrue(contains(lShape, Vec2(100.0,400.0)))
        assertFalse(contains(lShape, Vec2(500.0,500.0)))
    }

    @Test fun shortestGapToConcaveNotch() {
        assertEquals(300.0, polygonDistance(lShape, rectangle(500.0,500.0,100.0,100.0)))
    }

    @Test fun crossingNestedAndTouchingPolygonsHaveNoGap() {
        val bar = rectangle(0.0,20.0,200.0,20.0)
        for (other in listOf(rectangle(30.0,0.0,20.0,200.0),
            rectangle(5.0,22.0,20.0,5.0), rectangle(200.0,20.0,10.0,5.0))) {
            assertEquals(0.0, polygonDistance(bar, other))
        }
    }
}
