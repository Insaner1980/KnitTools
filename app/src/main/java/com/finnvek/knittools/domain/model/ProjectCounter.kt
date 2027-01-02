package com.finnvek.knittools.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class ProjectCounter(
    val id: Long = 0,
    val projectId: Long,
    val name: String,
    val count: Int = 0,
    val stepSize: Int = 1,
    val repeatAt: Int? = null,
    val sortOrder: Int = 0,
    // CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
    val createdAt: Long = System.currentTimeMillis(),
    val counterType: ProjectCounterType = ProjectCounterType.COUNT_UP,
    val startingStitches: Int? = null,
    val stitchChange: Int? = null,
    val shapeEveryN: Int? = null,
    val repeatStartRow: Int? = null,
    val repeatEndRow: Int? = null,
    val totalRepeats: Int? = null,
    val currentRepeat: Int? = null,
    val linkedToMainCounter: Boolean = false,
    val target: Int? = null,
    val unitType: MainCounterLabelType? = null,
    val customUnit: String? = null,
)
// CPD-ON
