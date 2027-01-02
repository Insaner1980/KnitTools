package com.finnvek.knittools.domain.model

import kotlinx.serialization.Serializable

enum class BodyMeasurement {
    CHEST,
    WAIST,
    HIP,
    SLEEVE,
    HEAD,
    FOOT,
}

@Serializable
data class CustomMeasurement(
    val label: String,
    val millimeters: Double,
)

@Serializable
data class CardMeasurements(
    val name: String,
    val clothing: String = "",
    val shoe: String = "",
    val lengths: Map<BodyMeasurement, Double> = emptyMap(),
    val custom: List<CustomMeasurement> = emptyList(),
    val notes: String = "",
    val inches: Boolean = false,
) {
    init {
        require(name.isNotBlank() && name.length <= NAME_LIMIT)
        require(clothing.length <= SIZE_LIMIT && shoe.length <= SIZE_LIMIT)
        require(notes.length <= NOTES_LIMIT && custom.size <= CUSTOM_LIMIT)
        require(lengths.values.all(::validLength))
        require(custom.all { it.label.isNotBlank() && it.label.length <= NAME_LIMIT && validLength(it.millimeters) })
    }

    companion object {
        const val NAME_LIMIT = 80
        const val SIZE_LIMIT = 40
        const val NOTES_LIMIT = 4000
        const val CUSTOM_LIMIT = 50

        fun validLength(mm: Double): Boolean = mm.isFinite() && mm > 0.0 && mm <= 1_000_000.0
    }
}

data class MeasurementCard(
    val id: Long,
    val data: CardMeasurements,
)
