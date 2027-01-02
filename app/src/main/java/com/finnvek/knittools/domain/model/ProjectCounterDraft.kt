package com.finnvek.knittools.domain.model

import kotlinx.serialization.Serializable

data class ProjectCounterDraft(
    val name: String,
    val repeatAt: Int?,
    val stepSize: Int,
    val counterType: ProjectCounterType = ProjectCounterType.COUNT_UP,
    val startingStitches: Int? = null,
    val stitchChange: Int? = null,
    val shapeEveryN: Int? = null,
    val repeatStartRow: Int? = null,
    val repeatEndRow: Int? = null,
    val totalRepeats: Int? = null,
    val currentRepeat: Int? = null,
    val linkedToMainCounter: Boolean = false,
    val count: Int = 0,
    val target: Int? = null,
    val unitType: MainCounterLabelType? = null,
    val customUnit: String? = null,
)

@Serializable
data class CounterSettings(
    val name: String?,
    val count: Int,
    val target: Int?,
    val stepSize: Int,
    val unitType: MainCounterLabelType?,
    val customUnit: String?,
    val linked: Boolean = false,
)

fun CounterProject.mainSettings() =
    CounterSettings(mainCounterName, count, targetRows, stepSize, mainCounterLabelType, mainCounterCustomLabel)
