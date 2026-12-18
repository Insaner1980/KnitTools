package com.finnvek.knittools.domain.model

import com.finnvek.knittools.domain.calculator.ProjectCounterLogic
import kotlinx.serialization.Serializable

@Serializable
internal data class CountCorrectionSource(
    val projectId: Long,
    val photoId: Long,
    val photoUri: String,
    val photoReading: Int,
    val photoCreatedAt: Long,
    val count: Int,
    val latestHistoryId: Long?,
    val labelType: MainCounterLabelType,
    val customLabel: String?,
    val stitchToReset: Int,
    val linked: List<LinkedCounterReading>,
) {
    fun linkedPreview(target: Int): List<Int> {
        val delta = target.toLong() - count
        return linked.map { ProjectCounterLogic.countAfterMainCounterDelta(it.count, delta) }
    }
}

@Serializable
internal data class LinkedCounterReading(
    val id: Long,
    val name: String,
    val count: Int,
)
