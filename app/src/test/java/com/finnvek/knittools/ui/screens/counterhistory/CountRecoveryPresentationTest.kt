package com.finnvek.knittools.ui.screens.counterhistory

import com.finnvek.knittools.domain.model.CounterHistory
import com.finnvek.knittools.domain.model.CounterHistoryAction
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.domain.model.ProgressPhoto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.ZoneId
import java.util.Locale

class CountRecoveryPresentationTest {
    private val taken = Instant.parse("2026-12-17T16:36:00Z").toEpochMilli()
    private val project = CounterProject(id = 9, name = "Syysneule", count = 45)
    private val photo = ProgressPhoto(id = 4, projectId = 9, photoUri = "test-photo", rowNumber = 42, createdAt = taken)
    private val format = CounterHistoryFormat(Locale.US, ZoneId.of("Europe/Helsinki"), "yyyy-MM-dd", "HH:mm")

    @Test
    fun strictlyLaterEventsOrderByTimestampThenHistoryId() {
        val events =
            listOf(
                event(7, 44, 45, 1),
                event(8, 80, 81, 0),
                event(6, 42, 44, 1),
                event(9, 41, 42, -1),
            )
        val result = present(events)
        assertEquals(
            listOf(6L, 7L),
            result.days
                .single()
                .rows
                .map { it.event.id },
        )
        assertEquals(
            listOf("42", "44"),
            result.days
                .single()
                .rows
                .map { it.previousValue },
        )
        assertEquals("45", result.currentCount)
        assertEquals("3", result.recordedIncrease)
        assertFalse(result.showDates)
    }

    @Test
    fun dateBoundariesUseLocalizedDayEvenWithIdenticalClockTimes() {
        val first = event(7, 42, 43, 60_000)
        val nextDay = event(8, 43, 45, 86_460_000)
        val result = present(listOf(nextDay, first))
        assertTrue(result.showDates)
        assertEquals(listOf("2026-12-17", "2026-12-18"), result.days.map { it.key })
        assertEquals(listOf("18:37", "18:37"), result.days.map { it.rows.single().time })
        assertTrue(present(listOf(nextDay)).showDates)
    }

    @Test
    fun arithmeticUsesKnownSnapshotsAndWidenedSubtraction() {
        val baseline = photo.copy(rowNumber = Int.MIN_VALUE)
        val high = project.copy(count = Int.MAX_VALUE)
        val result = present(listOf(event(1, Int.MIN_VALUE, Int.MAX_VALUE, 1)), high, listOf(baseline))
        assertEquals("2,147,483,647", result.currentCount)
        assertEquals("4,294,967,295", result.recordedIncrease)
    }

    @Test
    fun unknownBaselineDoesNotHideEventsOrCurrentZero() {
        val zero = photo.copy(rowNumber = 0, note = "  ")
        assertNull(zero.recordedCount)
        assertEquals(0, zero.copy(historyIdAtCapture = 3L).recordedCount)
        val result =
            present(listOf(event(1, 1, 0, 1, CounterHistoryAction.RESET)), project.copy(count = 0), listOf(zero))
        assertEquals("0", result.currentCount)
        assertEquals(zero, result.latestPhoto)
        assertEquals(
            1,
            result.days
                .single()
                .rows.size,
        )
        assertNull(result.recordedIncrease)
    }

    @Test
    fun lowerResetManualAndDiscontinuousChangesNeverClaimRecordedProgress() {
        val cases =
            listOf(
                event(1, 42, 40, 1, CounterHistoryAction.DECREASE),
                event(1, 42, 45, 1, CounterHistoryAction.CHANGED),
                event(1, 42, 0, 1, CounterHistoryAction.RESET),
                event(1, 43, 45, 1),
                event(1, 42, 44, 1),
            )
        for (history in cases) {
            val result = present(listOf(history))
            assertNull(result.recordedIncrease)
            assertEquals(
                history,
                result.days
                    .single()
                    .rows
                    .single()
                    .event,
            )
        }
    }

    @Test
    fun equalReadingsKeepBothEventsAndUndoRemovesOnlyWhatRepositoryRemoved() {
        val add = event(1, 42, 43, 1)
        val subtract = event(2, 43, 42, 2, CounterHistoryAction.DECREASE)
        val cancelOut = present(listOf(subtract, add), project.copy(count = 42))
        assertNull(cancelOut.recordedIncrease)
        assertEquals(
            listOf(add, subtract),
            cancelOut.days
                .single()
                .rows
                .map { it.event },
        )
        val afterUndo = present(listOf(add), project.copy(count = 43))
        assertEquals("1", afterUndo.recordedIncrease)
        assertEquals(
            add,
            afterUndo.days
                .single()
                .rows
                .single()
                .event,
        )
    }

    @Test
    fun absenceOfPhotoOrHistoryIsNotAReconciledDifference() {
        val newer = event(1, 42, 45, 1)
        val noPhoto = present(listOf(newer), photos = emptyList())
        val noHistory = present(emptyList())
        assertNull(noPhoto.latestPhoto)
        assertTrue(noPhoto.days.isEmpty())
        assertNull(noPhoto.recordedIncrease)
        assertEquals(photo, noHistory.latestPhoto)
        assertTrue(noHistory.days.isEmpty())
        assertNull(noHistory.recordedIncrease)
    }

    @Test
    fun onlyProjectPhotosAreUsedAndOpeningSelectsTheExactStillAvailableId() {
        val other = photo.copy(id = 60, projectId = 18, createdAt = taken + 600)
        val latest = photo.copy(id = 14, createdAt = taken + 1)
        val rows = listOf(event(4, 42, 45, 2))
        val photos = listOf(other, latest, photo)
        val result = present(rows, project.copy(name = "Renamed"), photos, opened = photo.id)
        assertEquals("Renamed", result.projectName)
        assertEquals(latest, result.latestPhoto)
        assertEquals(photo, result.openedPhoto)
        assertNull(present(rows, photos = photos.dropLast(1), opened = photo.id).openedPhoto)
        assertNull(present(rows, photos = photos, opened = other.id).openedPhoto)
    }

    @Test
    fun wordingUsesCraftWithoutAttachingAnEditableUnitToHistory() {
        val rows = listOf(event(1, 42, 45, 1))
        assertEquals(CraftType.KNITTING, present(rows).comparisonCraft)
        val crochet = project.copy(craftType = CraftType.CROCHET, mainCounterLabelType = MainCounterLabelType.ROUNDS)
        assertEquals(CraftType.CROCHET, present(rows, crochet).comparisonCraft)
        val custom =
            crochet.copy(
                mainCounterLabelType = MainCounterLabelType.CUSTOM,
                mainCounterCustomLabel = " Shells ",
            )
        val result = present(rows, custom)
        assertNull(result.comparisonCraft)
        assertEquals("3", result.recordedIncrease)
    }

    private fun present(
        events: List<CounterHistory>,
        current: CounterProject = project,
        photos: List<ProgressPhoto> = listOf(photo),
        opened: Long? = null,
    ) = presentCountRecovery(current, events, photos, opened, format)

    @Test
    fun `history boundary survives a clock rollback after capture`() {
        val rows = listOf(event(4, 42, 45, -2), event(3, 40, 42, 3))
        val result = present(rows, project, listOf(photo.copy(historyIdAtCapture = 3L)))
        assertEquals("3", result.recordedIncrease)
    }

    private fun event(
        id: Long,
        before: Int,
        after: Int,
        afterPhoto: Long,
        action: CounterHistoryAction = CounterHistoryAction.INCREASE,
    ) = CounterHistory(id, action, before, after, taken + afterPhoto)
}
