package com.whisker25cm.core.metrics

import com.whisker25cm.core.model.Evidence

data class DimensionResult(
    val score: Double?,
    val evidence: Evidence,
    val issues: List<Issue> = emptyList(),
    val message: String? = null,
    val exposedLengthMm: Double? = null
)

data class Issue(val text: String, val deduction: Double?, val evidence: Evidence)
