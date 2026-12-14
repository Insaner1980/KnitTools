package com.finnvek.knittools.ui.screens.counter

import com.finnvek.knittools.domain.model.SavedPattern
import com.finnvek.knittools.domain.model.SavedPatternSource
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CounterScreenDecisionsTest {
    @Test
    fun `pattern card action keeps metadata and document ownership separate`() {
        assertEquals(
            ProjectPatternCardAction.OpenPicker,
            projectPatternCardAction(hasMetadataLink = false, hasPrimaryDocument = false, primaryAvailable = false),
        )
        assertEquals(
            ProjectPatternCardAction.OpenMetadataDetail,
            projectPatternCardAction(hasMetadataLink = true, hasPrimaryDocument = false, primaryAvailable = false),
        )
        assertEquals(
            ProjectPatternCardAction.OpenPrimaryDocument,
            projectPatternCardAction(hasMetadataLink = false, hasPrimaryDocument = true, primaryAvailable = true),
        )
        assertEquals(
            ProjectPatternCardAction.OpenPrimaryDocument,
            projectPatternCardAction(hasMetadataLink = true, hasPrimaryDocument = true, primaryAvailable = true),
        )
        assertEquals(
            ProjectPatternCardAction.OpenDocumentRecovery,
            projectPatternCardAction(hasMetadataLink = true, hasPrimaryDocument = true, primaryAvailable = false),
        )
    }

    @Test
    fun `pattern card title is open for either metadata or readable documents`() {
        assertEquals(false, hasProjectPatternContent(hasMetadataLink = false, hasDocuments = false))
        assertEquals(true, hasProjectPatternContent(hasMetadataLink = true, hasDocuments = false))
        assertEquals(true, hasProjectPatternContent(hasMetadataLink = false, hasDocuments = true))
    }

    @Test
    fun pdfShortcutRequiresCurrentLoadedReadablePrimary() {
        val primary = counterPdfTestDocument(41L, primary = true)
        val ready =
            CounterUiState(
                projectId = 7L,
                documentsLoadedProjectId = 7L,
                patternLoadedProjectId = 7L,
                projectDocuments = listOf(counterPdfTestDocument(42L, primary = false), primary),
                projectDocumentAvailability = mapOf(41L to true, 42L to true),
            )
        assertEquals(primary, ready.counterPdfShortcutTarget())
        assertNull(ready.copy(projectId = null).counterPdfShortcutTarget())
        assertNull(ready.copy(isRestoringProject = true).counterPdfShortcutTarget())
        assertNull(ready.copy(documentsLoadedProjectId = 8L).counterPdfShortcutTarget())
        assertNull(ready.copy(patternLoadedProjectId = null).counterPdfShortcutTarget())
        assertNull(ready.copy(projectDocuments = emptyList()).counterPdfShortcutTarget())
        assertNull(ready.copy(projectDocumentAvailability = mapOf(42L to true)).counterPdfShortcutTarget())
        assertNull(
            ready.copy(projectDocumentAvailability = mapOf(41L to false, 42L to true)).counterPdfShortcutTarget(),
        )
        assertNull(ready.copy(projectDocuments = listOf(primary.copy(projectId = 8L))).counterPdfShortcutTarget())
        assertNull(
            ready.copy(projectDocuments = emptyList(), patternUri = primary.localPdfUri).counterPdfShortcutTarget(),
        )
        val web =
            SavedPattern(
                id = 9L,
                name = "Web instructions",
                designerName = null,
                source = SavedPatternSource.WebLink,
                originalUrl = "https://example.test/pattern",
            )
        assertNull(ready.copy(projectDocuments = emptyList(), linkedPattern = web).counterPdfShortcutTarget())
        assertEquals(primary, ready.copy(linkedPattern = web, isCompleted = true).counterPdfShortcutTarget())
    }

    @Test
    fun pdfShortcutFollowsPrimaryEvenWhenAnotherDocumentIsFirst() {
        val primary = counterPdfTestDocument(41L, primary = true)
        val secondary = counterPdfTestDocument(42L, primary = false)
        val state =
            CounterUiState(
                projectId = 7L,
                documentsLoadedProjectId = 7L,
                patternLoadedProjectId = 7L,
                projectDocuments = listOf(secondary, primary),
                projectDocumentAvailability = mapOf(41L to true, 42L to true),
            )
        assertEquals(41L, state.counterPdfShortcutTarget()?.id)
        val reordered =
            state.copy(
                projectDocuments = listOf(secondary.copy(isPrimary = true), primary.copy(isPrimary = false)),
            )
        assertEquals(42L, reordered.counterPdfShortcutTarget()?.id)
        val fallback = state.copy(projectDocuments = listOf(primary.copy(isPrimary = false), secondary))
        assertEquals(42L, fallback.counterPdfShortcutTarget()?.id)
    }

    @Test
    fun pdfShortcutRejectsAStaleDocumentButAcceptsReadingStateUpdates() {
        val displayed = counterPdfTestDocument(41L, primary = true)
        assertTrue(displayed.matchesCounterPdfTarget(displayed.copy(currentPage = 2, label = "Updated name")))
        assertFalse(displayed.matchesCounterPdfTarget(null))
        assertFalse(displayed.matchesCounterPdfTarget(displayed.copy(projectId = 8L)))
        assertFalse(displayed.matchesCounterPdfTarget(displayed.copy(id = 42L)))
        assertFalse(displayed.matchesCounterPdfTarget(displayed.copy(documentKey = "replacement")))
    }

    @Test
    fun `feature request opens feature when access is granted`() {
        val calls = mutableListOf<String>()

        requestCounterFeature(
            hasAccess = true,
            onOpenFeature = { calls += "feature" },
            onOpenUpgrade = { calls += "upgrade" },
        )

        assertEquals(listOf("feature"), calls)
    }

    @Test
    fun `feature request opens upgrade when access is denied`() {
        val calls = mutableListOf<String>()

        requestCounterFeature(
            hasAccess = false,
            onOpenFeature = { calls += "feature" },
            onOpenUpgrade = { calls += "upgrade" },
        )

        assertEquals(listOf("upgrade"), calls)
    }

    @Test
    fun `stitch tracking toggle asks for stitch count when enabling without stitches`() {
        val calls = mutableListOf<String>()

        handleStitchTrackingToggle(
            enabled = true,
            stitchCount = null,
            onRequestStitchCount = { calls += "count" },
            onSetStitchTrackingEnabled = { calls += "set:$it" },
        )

        assertEquals(listOf("count"), calls)
    }

    @Test
    fun `stitch tracking toggle updates setting when count exists or tracking is disabled`() {
        val calls = mutableListOf<String>()

        handleStitchTrackingToggle(
            enabled = true,
            stitchCount = 12,
            onRequestStitchCount = { calls += "count" },
            onSetStitchTrackingEnabled = { calls += "set:$it" },
        )
        handleStitchTrackingToggle(
            enabled = false,
            stitchCount = null,
            onRequestStitchCount = { calls += "count" },
            onSetStitchTrackingEnabled = { calls += "set:$it" },
        )

        assertEquals(listOf("set:true", "set:false"), calls)
    }
}
