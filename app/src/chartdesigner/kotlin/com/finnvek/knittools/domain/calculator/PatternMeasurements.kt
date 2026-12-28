package com.finnvek.knittools.domain.calculator

import kotlinx.serialization.Serializable

// Dimension names, rather than form positions, survive changes to the field order.
@Serializable
internal data class PatternMeasurements(
    val kind: Construction,
    val fit: Tailoring,
    val heel: HeelStyle,
    val thumb: ThumbStyle,
    val sizes: Int,
    val first: Map<Dimension, String>,
    val last: Map<Dimension, String>,
    val ease: String = "",
) {
    init {
        val fields = fit.dimensions(kind).toSet()
        require(sizes in 1..5 && first.keys == fields && last.keys.all { it in fields })
        require(ease.length <= 12 && (ease.isBlank() || (kind.hasShoulders && ease.trim().matches(Regex("-?[0-9]+([.,][0-9]+)?")))))
        require((first.values + last.values).all { it.length <= 12 && it.none(Char::isISOControl) })
        require(!fit.waist || kind.circularBody)
        require(fit.higher == HigherShoulder.Level || kind.hasShoulders)
        require(!fit.separateSleeves || kind.hasSleeves)
        require(!fit.differentArms || (fit.separateSleeves && kind == Construction.SetIn))
    }

    fun counts(gauge: ChartGauge): List<Map<Dimension, Int>> {
        require(gauge.ratio != null)
        val series = first.mapValues { (field, start) -> field.grades(start, last[field].orEmpty(), sizes, gauge, ease) }
        return List(sizes) { index -> series.mapValues { requireNotNull(it.value[index]) } }
    }
}
