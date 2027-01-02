package com.finnvek.knittools.domain.calculator

import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.ProjectCounter
import com.finnvek.knittools.domain.model.ProjectCounterType
import com.finnvek.knittools.domain.model.sanitizeMainCounterCustomLabel
import com.finnvek.knittools.domain.model.takeWithoutSplittingSurrogatePair

object ProjectCounterLogic {
    const val MAX_NAME_LENGTH = 50

    fun canLinkToMainCounter(counterType: ProjectCounterType): Boolean =
        counterType != ProjectCounterType.REPEAT_SECTION

    fun countAfterMainCounterDelta(
        count: Int,
        delta: Long,
    ): Int = (count.coerceAtLeast(0).toLong() + delta).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    fun enforceMainCounterLinkRules(counter: ProjectCounter): ProjectCounter =
        if (canLinkToMainCounter(counter.counterType)) {
            counter
        } else {
            counter.copy(linkedToMainCounter = false)
        }

    fun normalizeName(name: String): String = name.trim().takeWithoutSplittingSurrogatePair(MAX_NAME_LENGTH)

    fun validatedForPersistence(counter: ProjectCounter): ProjectCounter? {
        val name = normalizeName(counter.name)
        if (name.isBlank() || counter.count < 0 || counter.stepSize <= 0) return null

        val normalized =
            when (counter.counterType) {
                ProjectCounterType.COUNT_UP -> normalizeCountUp(counter, name)
                ProjectCounterType.REPEATING -> normalizeRepeating(counter, name)
                ProjectCounterType.SHAPING -> normalizeShaping(counter, name)
                ProjectCounterType.REPEAT_SECTION -> normalizeRepeatSection(counter, name)
            } ?: return null
        if (normalized.counterType != ProjectCounterType.COUNT_UP) {
            return enforceMainCounterLinkRules(normalized.copy(target = null, unitType = null, customUnit = null))
        }
        return normalized
    }

    private fun normalizeCountUp(
        counter: ProjectCounter,
        name: String,
    ): ProjectCounter? {
        if (counter.target != null && counter.target <= 0) return null
        val custom =
            if (counter.unitType == MainCounterLabelType.CUSTOM) {
                sanitizeMainCounterCustomLabel(counter.customUnit) ?: return null
            } else {
                null
            }
        return counter.copy(
            customUnit = custom,
            name = name,
            repeatAt = null,
            startingStitches = null,
            stitchChange = null,
            shapeEveryN = null,
            repeatStartRow = null,
            repeatEndRow = null,
            totalRepeats = null,
            currentRepeat = null,
        )
    }

    private fun normalizeRepeating(
        counter: ProjectCounter,
        name: String,
    ): ProjectCounter? {
        if (counter.repeatAt?.let { it > 0 } != true) return null
        return counter.copy(
            name = name,
            startingStitches = null,
            stitchChange = null,
            shapeEveryN = null,
            repeatStartRow = null,
            repeatEndRow = null,
            totalRepeats = null,
            currentRepeat = null,
        )
    }

    private fun normalizeShaping(
        counter: ProjectCounter,
        name: String,
    ): ProjectCounter? {
        if (
            counter.startingStitches?.let { it >= 0 } != true ||
            counter.stitchChange == null ||
            counter.shapeEveryN?.let { it > 0 } != true
        ) {
            return null
        }
        return counter.copy(
            name = name,
            repeatAt = null,
            repeatStartRow = null,
            repeatEndRow = null,
            totalRepeats = null,
            currentRepeat = null,
        )
    }

    private fun normalizeRepeatSection(
        counter: ProjectCounter,
        name: String,
    ): ProjectCounter? {
        val startRow = counter.repeatStartRow ?: return null
        val endRow = counter.repeatEndRow ?: return null
        val totalRepeats = counter.totalRepeats ?: return null
        if (startRow <= 0 || endRow < startRow || totalRepeats <= 0) return null
        return counter.copy(
            name = name,
            repeatAt = null,
            startingStitches = null,
            stitchChange = null,
            shapeEveryN = null,
            linkedToMainCounter = false,
        )
    }

    fun increment(counter: ProjectCounter): ProjectCounter {
        if (counter.counterType == ProjectCounterType.REPEAT_SECTION) {
            return counter
        }
        val count = counter.count.coerceAtLeast(0)
        val stepSize = counter.stepSize.coerceAtLeast(1)
        val newCount = count.toLong() + stepSize
        val repeatAt = counter.repeatAt
        // Vain REPEATING-tyyppi palaa alkuun; SHAPING ja COUNT_UP laskevat normaalisti.
        val nextCount =
            if (
                counter.counterType == ProjectCounterType.REPEATING &&
                repeatAt != null &&
                repeatAt > 0 &&
                newCount >= repeatAt.toLong()
            ) {
                ((newCount - 1L) % repeatAt.toLong() + 1L).toInt()
            } else {
                newCount.coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            }
        return counter.copy(count = nextCount, stepSize = stepSize)
    }

    fun decrement(counter: ProjectCounter): ProjectCounter {
        if (counter.counterType == ProjectCounterType.REPEAT_SECTION) {
            return counter
        }
        val count = counter.count.coerceAtLeast(0)
        val stepSize = counter.stepSize.coerceAtLeast(1)
        val newCount = (count.toLong() - stepSize).coerceAtLeast(0L).toInt()
        return counter.copy(count = newCount, stepSize = stepSize)
    }
}
