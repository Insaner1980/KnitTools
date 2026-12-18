package com.finnvek.knittools.ui.screens.pattern

import com.finnvek.knittools.domain.model.PatternImageAdjustment
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternImageImportStateTest {
    @Test
    fun `old drafts restore with zero adjustment and persisted out of range values are bounded`() {
        val legacy = """[{"id":"a","sourceUri":"a","stagedPath":"p","byteCount":1,"width":200,"height":120}]"""
        val page = decodeStagedPatternPages(legacy).single()
        assertEquals(PatternImageAdjustment(), page.adjustment)
        val adjusted = page.copy(adjustment = PatternImageAdjustment(3, -35))
        assertEquals(adjusted, decodeStagedPatternPages(encodeStagedPatternPages(listOf(adjusted))).single())
        val invalid = page.copy(adjustment = PatternImageAdjustment(-5, 751))
        assertEquals(
            PatternImageAdjustment(3, 150),
            decodeStagedPatternPages(encodeStagedPatternPages(listOf(invalid))).single().adjustment,
        )
    }

    @Test
    fun `accepted metadata follows a page through reorder append removal and retry`() {
        val original = page("a", 1)
        val corrected = page("b", 1)
        val third = page("c", 1)
        val adjustment = PatternImageAdjustment(3, -35)
        val state =
            PatternImageImportUiState(7, "session", selection = PatternImageSelection(listOf(original, corrected)))
        val accepted = requireNotNull(state.withAdjustment(7, "session", corrected, adjustment))
        val reordered = accepted.selection.moveEarlier(1).remove(original.id)
        val appended = reordered.append(listOf(third)) as PatternImageAppendResult.Accepted
        assertEquals(listOf(corrected.copy(adjustment = adjustment), third), appended.selection.pages)
        val failed = accepted.copy(phase = PatternImageImportPhase.ERROR, error = PatternImageImportError.CONVERSION)
        assertEquals(accepted.selection, failed.beginConversion()?.selection)
        assertEquals(
            state.selection,
            accepted.withAdjustment(7, "session", accepted.selection.pages[1], PatternImageAdjustment())?.selection,
        )
    }

    @Test
    fun `stale invalid busy or pending pages cannot accept an adjustment`() {
        val page = page("a", 1)
        val state = PatternImageImportUiState(7, "session", selection = PatternImageSelection(listOf(page)))
        val adjustment = PatternImageAdjustment(3, -35)
        assertNull(state.withAdjustment(8, "session", page, adjustment))
        assertNull(state.withAdjustment(7, "old-session", page, adjustment))
        assertNull(state.withAdjustment(7, "session", page.copy(stagedPath = "other-path"), adjustment))
        val blocked =
            listOf(
                state.copy(attachmentPending = true),
                state.copy(pickerRequestId = "pending"),
                state.copy(cameraCapturePending = true),
                state.copy(invalidPageIds = setOf(page.id)),
            ) +
                PatternImageImportPhase.entries
                    .filterNot { it in setOf(PatternImageImportPhase.READY, PatternImageImportPhase.ERROR) }
                    .map { state.copy(phase = it) }
        blocked.forEach { assertNull(it.withAdjustment(7, "session", page, adjustment)) }
    }

    @Test
    fun `late preview failure preserves a replaced page and a pending attachment`() {
        val original = page("old", 10L)
        val replacement = page("new", 20L, id = original.id)
        val state = PatternImageImportUiState(selection = PatternImageSelection(listOf(replacement)))
        assertEquals(state, state.withFailedPreview(original))

        val pending = state.copy(attachmentPending = true)
        assertEquals(pending, pending.withFailedPreview(replacement))
    }

    @Test
    fun `append keeps first exact URI occurrence and preserves order`() {
        val existing = PatternImageSelection(listOf(page("a", 10L)))

        val result =
            existing.append(
                listOf(
                    page("a", 10L, id = "duplicate-existing"),
                    page("b", 20L),
                    page("b", 20L, id = "duplicate-batch"),
                    page("c", 30L),
                ),
            )

        assertTrue(result is PatternImageAppendResult.Accepted)
        result as PatternImageAppendResult.Accepted
        assertEquals(listOf("a", "b", "c"), result.selection.pages.map { it.sourceUri })
        assertEquals(2, result.duplicatesIgnored)
    }

    @Test
    fun `append rejects whole batch when page limit would be exceeded`() {
        val existingPages =
            (1 until PatternImageImportLimits.MAX_PAGES).map {
                page("existing-$it", 1L)
            }
        val existing = PatternImageSelection(existingPages)

        val result = existing.append(listOf(page("new-a", 1L), page("new-b", 1L)))

        assertEquals(PatternImageAppendResult.PageLimitExceeded, result)
        assertEquals(PatternImageImportLimits.MAX_PAGES - 1, existing.pages.size)
    }

    @Test
    fun `append rejects whole batch when total staged bytes would be exceeded`() {
        val existing = PatternImageSelection(listOf(page("existing", PatternImageImportLimits.MAX_TOTAL_BYTES - 5L)))

        val result = existing.append(listOf(page("new", 6L)))

        assertEquals(PatternImageAppendResult.TotalBytesExceeded, result)
        assertEquals(listOf("existing"), existing.pages.map { it.sourceUri })
    }

    @Test
    fun `move and remove keep an explicit stable page order`() {
        val selection = PatternImageSelection(listOf(page("a", 1L), page("b", 1L), page("c", 1L)))

        assertFalse(selection.canMoveEarlier(0))
        assertFalse(selection.canMoveLater(2))
        assertEquals(listOf("b", "a", "c"), selection.moveEarlier(1).pages.map { it.sourceUri })
        assertEquals(listOf("a", "c", "b"), selection.moveLater(1).pages.map { it.sourceUri })
        assertEquals(listOf("a", "c"), selection.remove("b").pages.map { it.sourceUri })
    }

    @Test
    fun `stable staged references survive serialization without bitmap state`() {
        val pages = listOf(page("content://provider/a", 42L, stagedPath = "pattern_captures/7/session/page.img"))

        val restored = decodeStagedPatternPages(encodeStagedPatternPages(pages))

        assertEquals(pages, restored)
    }

    @Test
    fun `conversion starts once and reports bounded progress`() {
        val ready = PatternImageImportUiState(selection = PatternImageSelection(listOf(page("a", 1L))))

        val converting = ready.beginConversion()

        assertEquals(PatternImageImportPhase.CONVERTING, converting?.phase)
        assertNull(converting?.beginConversion())
        assertEquals(PatternImageProgress(currentPage = 1, totalPages = 1), converting?.withProgress(1, 1)?.progress)
    }

    private fun page(
        sourceUri: String,
        bytes: Long,
        id: String = sourceUri,
        stagedPath: String = "pattern_captures/7/session/$id.img",
    ) = StagedPatternPage(
        id = id,
        sourceUri = sourceUri,
        stagedPath = stagedPath,
        byteCount = bytes,
        width = 100,
        height = 200,
    )
}
