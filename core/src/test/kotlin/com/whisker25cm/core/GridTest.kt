package com.whisker25cm.core

import com.whisker25cm.core.geom.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class GridTest {
    @Test fun eightMetreRoomAndBounds() {
        val zone = Zone("room", rectangle(-100.0,200.0,8000.0,8000.0),emptyList())
        val g = buildGrid(room().copy(zones=listOf(zone)))
        assertEquals(160,g.cols)
        assertEquals(160,g.rows)
        assertEquals(25600,g.free.size)
        assertEquals(-1,g.indexOf(Vec2(-100.1,300.0)))
        assertEquals(-1,g.indexOf(Vec2(7900.0,300.0)))
        assertEquals(987,g.indexOf(g.cellCenter(987)))
    }
    @Test fun fourNeighbourBudgetIgnoresFurniture() {
        val g = buildGrid(walledRooms().copy(platforms=listOf(platform("cab",500.0))))
        val r = reachableWithinMm(g,Vec2(1000.0,1000.0),150.0)
        assertTrue(r[g.indexOf(Vec2(1100.0,1050.0))])
        assertFalse(r[g.indexOf(Vec2(1100.0,1100.0))])
    }
    @Test fun wallAndDoor() {
        val g = buildGrid(walledRooms())
        val r = reachableWithinMm(g,Vec2(1000.0,1000.0),1500.0)
        assertFalse(r[g.indexOf(Vec2(1000.0,2400.0))])
        val atDoor = reachableWithinMm(g,Vec2(3900.0,1950.0),100.0)
        assertTrue(atDoor[g.indexOf(Vec2(3900.0,2050.0))])
    }
}
