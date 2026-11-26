package com.whisker25cm.core

import com.whisker25cm.core.report.*
import com.whisker25cm.core.model.*
import kotlin.test.*

class SafetyTest {
    private fun warnings(w: WindowOpening) = windowWarnings(room().copy(windows=listOf(w)))
    @Test fun unprotectedWindow() {
        val issue = warnings(windowOpenable()).single()
        assertNotEquals(Evidence.E4_UNKNOWN, issue.evidence)
        assertNull(issue.deduction)
        assertTrue("建议加装" in issue.text)
    }
    @Test fun unknownIsObservationOnly() {
        val issue = warnings(windowOpenable().copy(evidence=Evidence.E4_UNKNOWN)).single()
        assertTrue(issue.text.startsWith("确认"))
        assertEquals(Evidence.E4_UNKNOWN,issue.evidence)
        assertNull(issue.deduction)
    }
    @Test fun screen() { assertTrue(warnings(windowOpenable().copy(hasScreen=true)).isEmpty()) }
}
