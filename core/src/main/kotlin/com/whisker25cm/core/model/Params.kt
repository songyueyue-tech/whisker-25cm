package com.whisker25cm.core.model

data class JumpParams(
    val maxUpMm: Double,
    val maxDownMm: Double,
    val maxFlatGapMm: Double,
    val maxUpGapMm: Double,
    val maxDownGapMm: Double,
    val levelBandMm: Double = 300.0,
    val coverTargetRatio: Double = 0.08,
    val foodLitterMinMm: Double = 1500.0,
    val foodWaterMinMm: Double = 1000.0,
    val noiseRadiusMm: Double = 2000.0,
    val refugeDensityMm2: Double = 20_000_000.0,  // mm²，即 20㎡
    val minClearanceMm: Double = 250.0,           // 落点最小净空，见 §4.6
    val evidence: Evidence = Evidence.E3_DEFAULT  // 阈值本身的证据等级，见 §9.1
)

val ADULT_PARAMS = JumpParams(900.0, 1800.0, 1500.0, 600.0, 1000.0)
val KITTEN_PARAMS = JumpParams(500.0, 1000.0, 800.0, 350.0, 600.0)
val SENIOR_PARAMS = JumpParams(400.0, 600.0, 600.0, 300.0, 400.0)

fun BodyPreset.jumpParams(): JumpParams = when (this) {
    BodyPreset.ADULT -> ADULT_PARAMS
    BodyPreset.KITTEN -> KITTEN_PARAMS
    BodyPreset.SENIOR -> SENIOR_PARAMS
}
