package com.whisker25cm.core

import com.whisker25cm.core.geom.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class SamplingTest {
    @Test fun segmentIncludesBothEnds() {
        assertEquals(listOf(Vec2(0.0,0.0),Vec2(20.0,0.0),Vec2(40.0,0.0)),
            sampleSegment(Vec2(0.0,0.0),Vec2(40.0,0.0),20.0))
    }
    @Test fun polygonKeepsCornersOnce() {
        val poly = rectangle(0.0,0.0,40.0,20.0)
        val points = samplePolygon(poly,20.0)
        assertEquals(6,points.size)
        assertTrue(points.containsAll(poly))
        assertEquals(points.distinct(),points)
    }
    @Test fun bearingsAndGap() {
        val origin = Vec2(0.0,0.0)
        assertEquals(270.0,angleOf(origin,Vec2(0.0,-2.0)))
        assertEquals(5.0,distanceToPolyline(Vec2(7.0,5.0),listOf(origin,Vec2(10.0,0.0))))
    }
}
