package com.finnvek.knittools.data.local

import com.finnvek.knittools.domain.model.READING_LINE_MAX_Y_FRACTION
import com.finnvek.knittools.domain.model.READING_LINE_MIN_Y_FRACTION
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

internal object LinkedCounterDeltas {
    // Keep the existing flat ID-to-delta format. The optional photo ID belongs to a correction.
    private const val PHOTO_ID = "photoId"
    private const val DOCUMENT_ID = "documentId"
    private const val PAGE = "page"
    private const val LINE_Y = "lineYBits"
    private const val MOVED_PAGE = "movedPage"
    private const val MOVED_Y = "movedLineYBits"
    private const val LINE_TRACKED = "lineTracked"

    fun encode(
        deltas: Map<Long, Int>,
        photoId: Long? = null,
        line: ReadingLineUndo? = null,
        lineTracked: Boolean = line != null,
    ): String {
        if (photoId == null && !lineTracked) return Json.encodeToString(deltas)
        val entries = deltas.entries.associateTo(mutableMapOf()) { (id, delta) -> id.toString() to delta.toLong() }
        if (photoId != null) entries[PHOTO_ID] = photoId
        // Preserve the origin-only format when rebasing a legacy backup.
        if (lineTracked && (line == null || line.movedY != null)) entries[LINE_TRACKED] = 1L
        if (line != null) {
            entries[DOCUMENT_ID] = line.documentId
            entries[PAGE] = line.page.toLong()
            entries[LINE_Y] = line.y.toBits().toLong()
            if (line.movedY != null) {
                entries[MOVED_PAGE] = line.movedPage.toLong()
                entries[MOVED_Y] = line.movedY.toBits().toLong()
            }
        }
        return Json.encodeToString(entries)
    }

    fun decode(value: String): Map<Long, Int> = decodeSnapshot(value).deltas

    fun decodeSnapshot(value: String): Snapshot {
        val entries = Json.decodeFromString<Map<String, Long>>(value).toMutableMap()
        val photoId = entries.remove(PHOTO_ID)
        require(photoId == null || photoId > 0L)
        val tracked = entries.remove(LINE_TRACKED)
        require(tracked == null || tracked == 1L)
        val line =
            entries.remove(DOCUMENT_ID)?.let { id ->
                val (page, y) = requireNotNull(entries.removePosition(PAGE, LINE_Y))
                val moved = entries.removePosition(MOVED_PAGE, MOVED_Y)
                require(id > 0 && (tracked != null) == (moved != null))
                ReadingLineUndo(id, page, y, moved?.first ?: page, moved?.second)
            }
        val deltas =
            entries
                .map { (key, delta) ->
                    val id = key.toLong()
                    require(id > 0L && delta in -Int.MAX_VALUE.toLong()..Int.MAX_VALUE.toLong())
                    id to delta.toInt()
                }.toMap()
        return Snapshot(deltas, photoId, line, lineTracked = tracked != null || line != null)
    }

    private fun MutableMap<String, Long>.removePosition(
        pageKey: String,
        yKey: String,
    ): Pair<Int, Float>? {
        val page = remove(pageKey) ?: return null
        val bits = requireNotNull(remove(yKey))
        require(page in 0L..Int.MAX_VALUE.toLong() && bits in 0L..Int.MAX_VALUE.toLong())
        val y = Float.fromBits(bits.toInt())
        require(y in READING_LINE_MIN_Y_FRACTION..READING_LINE_MAX_Y_FRACTION)
        return page.toInt() to y
    }

    /** Lukuviivan paikka ennen muutosta ja heti sen jälkeen. */
    data class ReadingLineUndo(
        val documentId: Long,
        val page: Int,
        val y: Float,
        val movedPage: Int,
        // Older clamped moves stored only the origin, on the same page.
        val movedY: Float?,
    )

    data class Snapshot(
        val deltas: Map<Long, Int>,
        val photoId: Long?,
        val line: ReadingLineUndo? = null,
        // Vanhat rivit eivät kerro viivan lähtöpaikkaa. Niiden kumoaminen seuraa vain rivimuutosta.
        val lineTracked: Boolean = line != null,
    )
}
