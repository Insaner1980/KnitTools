package com.finnvek.knittools.domain.model

import kotlinx.serialization.Serializable
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

@Serializable
internal data class PatternImageAdjustment(
    val quarterTurns: Int = 0,
    val fineTenths: Int = 0,
) {
    val degrees: Float get() = quarterTurns * 90f + fineTenths / 10f

    fun normalized() = PatternImageAdjustment(Math.floorMod(quarterTurns, 4), fineTenths.coerceIn(MIN_FINE, MAX_FINE))

    fun rotateLeft() = copy(quarterTurns = (quarterTurns + 3) % 4)

    fun bounds(
        width: Double,
        height: Double,
    ): PatternImageBounds {
        val radians = Math.toRadians(fineTenths / 10.0)
        val c = cos(radians)
        val s = sin(radians)
        val (cosine, sine) =
            when (quarterTurns) {
                1 -> -s to c
                2 -> -c to -s
                3 -> s to -c
                else -> c to s
            }
        return PatternImageBounds(
            width = width * abs(cosine) + height * abs(sine),
            height = width * abs(sine) + height * abs(cosine),
            cosine = cosine,
            sine = sine,
        )
    }

    companion object {
        const val MIN_FINE = -150
        const val MAX_FINE = 150
    }
}

internal data class PatternImageBounds(
    val width: Double,
    val height: Double,
    val cosine: Double,
    val sine: Double,
)
