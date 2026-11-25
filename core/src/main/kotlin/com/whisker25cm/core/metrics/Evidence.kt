package com.whisker25cm.core.metrics

import com.whisker25cm.core.model.Evidence

val Evidence.rank: Int get() = ordinal

fun combine(vararg evidence: Evidence): Evidence =
    evidence.maxByOrNull { it.rank } ?: Evidence.E4_UNKNOWN
