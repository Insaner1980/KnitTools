package com.finnvek.knittools.domain.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.jsonObject
import kotlin.math.pow
import kotlin.math.round

object PatternAnnotationPayloadCodec {
    const val CURRENT_VERSION = 1
    const val MAX_PAYLOAD_BYTES = 256 * 1_024

    private val payloadJson =
        Json {
            encodeDefaults = true
            ignoreUnknownKeys = true
        }

    fun encode(
        kind: PatternAnnotationKind,
        payload: PatternAnnotationPayload,
    ): EncodedPatternAnnotationPayload? {
        val sanitized = sanitizePayload(kind, payload) ?: return null
        val json = encodeSanitizedPayload(kind, sanitized) ?: return null
        if (json.encodeToByteArray().size > MAX_PAYLOAD_BYTES) return null
        return EncodedPatternAnnotationPayload(CURRENT_VERSION, json)
    }

    fun decode(
        kind: PatternAnnotationKind,
        encoded: EncodedPatternAnnotationPayload,
    ): PatternAnnotationPayload? = decode(kind, encoded.payloadVersion, encoded.payloadJson)

    fun replaceText(
        payloadVersion: Int,
        json: String,
        text: String,
    ): String? {
        if (text.isBlank() || text.length > MAX_PAYLOAD_BYTES) return null
        if (decode(PatternAnnotationKind.TEXT_BOX, payloadVersion, json) !is TextBoxPayload) return null
        val fields = payloadJson.parseToJsonElement(json).jsonObject
        val updated = JsonObject(fields + ("text" to JsonPrimitive(text))).toString()
        return updated.takeIf { decode(PatternAnnotationKind.TEXT_BOX, payloadVersion, it) != null }
    }

    internal fun preserveUnknownFields(
        originalJson: String,
        updatedJson: String,
    ): String =
        try {
            val original = payloadJson.parseToJsonElement(originalJson)
            val updated = payloadJson.parseToJsonElement(updatedJson)
            mergePayloadFields(original, updated).toString()
        } catch (_: IllegalArgumentException) {
            updatedJson
        }

    private fun mergePayloadFields(
        original: JsonElement,
        updated: JsonElement,
    ): JsonElement =
        when {
            original is JsonObject && updated is JsonObject -> {
                val updatedFields =
                    updated.mapValues { (key, value) ->
                        original[key]?.let { mergePayloadFields(it, value) } ?: value
                    }
                JsonObject(original + updatedFields)
            }

            original is JsonArray && updated is JsonArray && original.size == updated.size -> {
                JsonArray(updated.mapIndexed { index, value -> mergePayloadFields(original[index], value) })
            }

            else -> {
                updated
            }
        }

    fun decode(
        kind: PatternAnnotationKind,
        payloadVersion: Int,
        json: String,
    ): PatternAnnotationPayload? {
        if (payloadVersion != CURRENT_VERSION || json.encodeToByteArray().size > MAX_PAYLOAD_BYTES) return null
        val decoded =
            runCatching {
                when (kind) {
                    PatternAnnotationKind.FREEHAND,
                    PatternAnnotationKind.HIGHLIGHTER,
                    -> {
                        payloadJson.decodeFromString(FreehandPayload.serializer(), json)
                    }

                    PatternAnnotationKind.LINE,
                    PatternAnnotationKind.ARROW,
                    PatternAnnotationKind.RECTANGLE,
                    PatternAnnotationKind.ELLIPSE,
                    -> {
                        payloadJson.decodeFromString(ShapePayload.serializer(), json)
                    }

                    PatternAnnotationKind.TEXT_BOX -> {
                        payloadJson.decodeFromString(
                            TextBoxPayload.serializer(),
                            json,
                        )
                    }

                    PatternAnnotationKind.CALLOUT -> {
                        payloadJson.decodeFromString(
                            CalloutPayload.serializer(),
                            json,
                        )
                    }

                    PatternAnnotationKind.CHART_REGION -> {
                        payloadJson.decodeFromString(
                            ChartRegionPayload.serializer(),
                            json,
                        )
                    }

                    PatternAnnotationKind.CHART_TRACKER -> {
                        payloadJson.decodeFromString(
                            ChartTrackerPayload.serializer(),
                            json,
                        )
                    }
                }
            }.getOrNull() ?: return null
        return sanitizePayload(kind, decoded)
    }

    private fun encodeSanitizedPayload(
        kind: PatternAnnotationKind,
        payload: PatternAnnotationPayload,
    ): String? =
        when (kind) {
            PatternAnnotationKind.FREEHAND,
            PatternAnnotationKind.HIGHLIGHTER,
            -> encodeTyped(payload, FreehandPayload.serializer())

            PatternAnnotationKind.LINE,
            PatternAnnotationKind.ARROW,
            PatternAnnotationKind.RECTANGLE,
            PatternAnnotationKind.ELLIPSE,
            -> encodeTyped(payload, ShapePayload.serializer())

            PatternAnnotationKind.TEXT_BOX -> encodeTyped(payload, TextBoxPayload.serializer())

            PatternAnnotationKind.CALLOUT -> encodeTyped(payload, CalloutPayload.serializer())

            PatternAnnotationKind.CHART_REGION -> encodeTyped(payload, ChartRegionPayload.serializer())

            PatternAnnotationKind.CHART_TRACKER -> encodeTyped(payload, ChartTrackerPayload.serializer())
        }

    @Suppress("UNCHECKED_CAST")
    private fun <T : PatternAnnotationPayload> encodeTyped(
        payload: PatternAnnotationPayload,
        serializer: KSerializer<T>,
    ): String? = runCatching { payloadJson.encodeToString(serializer, payload as T) }.getOrNull()
}

private fun sanitizePayload(
    kind: PatternAnnotationKind,
    payload: PatternAnnotationPayload,
): PatternAnnotationPayload? =
    when (kind) {
        PatternAnnotationKind.FREEHAND,
        PatternAnnotationKind.HIGHLIGHTER,
        -> (payload as? FreehandPayload)?.sanitize()

        PatternAnnotationKind.LINE,
        PatternAnnotationKind.ARROW,
        -> (payload as? ShapePayload)?.sanitize(requireArea = false)

        PatternAnnotationKind.RECTANGLE,
        PatternAnnotationKind.ELLIPSE,
        -> (payload as? ShapePayload)?.sanitize(requireArea = true)

        PatternAnnotationKind.TEXT_BOX -> (payload as? TextBoxPayload)?.sanitize()

        PatternAnnotationKind.CALLOUT -> (payload as? CalloutPayload)?.sanitize()

        PatternAnnotationKind.CHART_REGION -> (payload as? ChartRegionPayload)?.sanitize()

        PatternAnnotationKind.CHART_TRACKER -> (payload as? ChartTrackerPayload)?.sanitize()
    }

private fun FreehandPayload.sanitize(): FreehandPayload? {
    if (points.isEmpty() && legacyPathData.isNullOrBlank()) return null
    if (points.size > PatternAnnotationLimits.MAX_FREEHAND_POINTS) return null
    val sanitizedPoints = points.map { point -> point.sanitize() ?: return null }
    val sanitizedWidth = strokeWidth.sanitizeStrokeWidth() ?: return null
    return copy(points = sanitizedPoints, strokeWidth = sanitizedWidth)
}

private fun ShapePayload.sanitize(requireArea: Boolean): ShapePayload? {
    val sanitizedStart = start.sanitize() ?: return null
    val sanitizedEnd = end.sanitize() ?: return null
    if (sanitizedStart.x == sanitizedEnd.x && sanitizedStart.y == sanitizedEnd.y) return null
    if (requireArea && (sanitizedStart.x == sanitizedEnd.x || sanitizedStart.y == sanitizedEnd.y)) return null
    return copy(
        start = sanitizedStart,
        end = sanitizedEnd,
        strokeWidth = strokeWidth.sanitizeStrokeWidth() ?: return null,
        fillAlpha = fillAlpha.sanitizeUnit() ?: return null,
    )
}

private fun TextBoxPayload.sanitize(): TextBoxPayload? {
    if (text.isBlank()) return null
    return copy(
        bounds = bounds.sanitizeArea() ?: return null,
        textSizeSp =
            textSizeSp
                .takeIf(Float::isFinite)
                ?.coerceIn(PatternAnnotationLimits.MIN_TEXT_SIZE_SP, PatternAnnotationLimits.MAX_TEXT_SIZE_SP)
                ?.roundToAnnotationPrecision() ?: return null,
        backgroundAlpha = backgroundAlpha.sanitizeUnit() ?: return null,
    )
}

private fun CalloutPayload.sanitize(): CalloutPayload? {
    if (title.isBlank() && description.isBlank()) return null
    return copy(bounds = bounds.sanitizeArea() ?: return null)
}

private fun ChartRegionPayload.sanitize(): ChartRegionPayload? {
    if (name.isBlank() || !PatternAnnotationLimits.isValidChartDimensions(rows, columns)) return null
    return copy(bounds = bounds.sanitizeArea() ?: return null)
}

private fun ChartTrackerPayload.sanitize(): ChartTrackerPayload? {
    val sanitizedExtraCounterId =
        when (counterType) {
            ChartCounterType.MAIN -> null
            ChartCounterType.EXTRA -> extraCounterId?.takeIf { it > 0L } ?: return null
        }
    return copy(
        region = region.sanitize() ?: return null,
        extraCounterId = sanitizedExtraCounterId,
        highlightAlpha = highlightAlpha.sanitizeUnit() ?: return null,
    )
}

private fun NormalizedPatternPoint.sanitize(): NormalizedPatternPoint? =
    copy(
        x = x.sanitizeUnit() ?: return null,
        y = y.sanitizeUnit() ?: return null,
        pressure = pressure.sanitizeUnit() ?: return null,
    )

private fun NormalizedPatternBounds.sanitize(): NormalizedPatternBounds? {
    val sanitizedLeft = left.sanitizeUnit() ?: return null
    val sanitizedTop = top.sanitizeUnit() ?: return null
    val sanitizedRight = right.sanitizeUnit() ?: return null
    val sanitizedBottom = bottom.sanitizeUnit() ?: return null
    return NormalizedPatternBounds(
        left = minOf(sanitizedLeft, sanitizedRight),
        top = minOf(sanitizedTop, sanitizedBottom),
        right = maxOf(sanitizedLeft, sanitizedRight),
        bottom = maxOf(sanitizedTop, sanitizedBottom),
    )
}

private fun NormalizedPatternBounds.sanitizeArea(): NormalizedPatternBounds? =
    sanitize()?.takeIf { bounds -> bounds.left < bounds.right && bounds.top < bounds.bottom }

private fun Float.sanitizeUnit(): Float? =
    takeIf(Float::isFinite)
        ?.coerceIn(0f, 1f)
        ?.roundToAnnotationPrecision()

private fun Float.sanitizeStrokeWidth(): Float? =
    takeIf(Float::isFinite)
        ?.coerceIn(PatternAnnotationLimits.MIN_STROKE_WIDTH, PatternAnnotationLimits.MAX_STROKE_WIDTH)
        ?.roundToAnnotationPrecision()

private fun Float.roundToAnnotationPrecision(): Float {
    val factor = 10f.pow(PatternAnnotationLimits.COORDINATE_DECIMAL_PLACES)
    return round(this * factor) / factor
}
