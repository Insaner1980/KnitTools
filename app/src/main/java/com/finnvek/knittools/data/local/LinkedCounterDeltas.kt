package com.finnvek.knittools.data.local

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object LinkedCounterDeltas {
    // Keep the existing flat ID-to-delta format. The optional photo ID belongs to a correction.
    private const val PHOTO_ID = "photoId"

    fun encode(
        deltas: Map<Long, Int>,
        photoId: Long? = null,
    ): String {
        if (photoId == null) return Json.encodeToString(deltas)
        val entries = deltas.mapKeys { (id, _) -> id.toString() }.mapValues { (_, delta) -> delta.toLong() }
        return Json.encodeToString(entries + (PHOTO_ID to photoId))
    }

    fun decode(value: String): Map<Long, Int> = decodeSnapshot(value).deltas

    fun decodeSnapshot(value: String): Snapshot {
        val entries = Json.decodeFromString<Map<String, Long>>(value)
        val photoId = entries[PHOTO_ID]
        require(photoId == null || photoId > 0L)
        val deltas =
            entries
                .filterKeys { it != PHOTO_ID }
                .map { (key, delta) ->
                    val id = key.toLong()
                    require(id > 0L && delta in -Int.MAX_VALUE.toLong()..Int.MAX_VALUE.toLong())
                    id to delta.toInt()
                }.toMap()
        return Snapshot(deltas, photoId)
    }

    data class Snapshot(
        val deltas: Map<Long, Int>,
        val photoId: Long?,
    )
}
