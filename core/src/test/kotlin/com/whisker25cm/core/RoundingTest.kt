package com.whisker25cm.core

import com.whisker25cm.core.metrics.*
import kotlin.test.*

class RoundingTest {
    @Test fun `final score rounds to one decimal`() {
        assertEquals(18.9, round1(18.875))
    }
}
