package com.finnvek.knittools.repository

import org.junit.Assert.assertEquals
import org.junit.Test

class CounterRepositoryNotesMergeTest {
    @Test
    fun `concurrent edits to separate lines preserve both changes without stale copies`() {
        val base = "Needles: 3\nYarn: cotton"
        val local = "Needles: 4\nYarn: cotton"
        val external = "Needles: 3\nYarn: wool"
        val merged = "Needles: 4\nYarn: wool"

        assertEquals(merged, mergeProjectNotes(base, local, external))
        assertEquals(merged, mergeProjectNotes(base, external, local))
        assertEquals(merged, mergeProjectNotes(base, local, merged))
    }

    @Test
    fun `a line insertion or deletion merges with a separate line replacement`() {
        val base = "Needles: 3\nGauge: 20\nYarn: cotton"
        val external = "Needles: 3\nGauge: 20\nYarn: wool"
        val deleted = "Needles: 3\nYarn: cotton"
        val inserted = "Needles: 3\nHook: 2\nGauge: 20\nYarn: cotton"

        assertEquals("Needles: 3\nYarn: wool", mergeProjectNotes(base, deleted, external))
        assertEquals("Needles: 3\nHook: 2\nGauge: 20\nYarn: wool", mergeProjectNotes(base, inserted, external))
    }

    @Test
    fun replayingDeletionOfARepeatedBlockPreservesTheCommittedMerge() {
        val separator = "\n\n---\n\n"
        val base = "A${separator}A"
        val requested = "A"
        val stored = "B$separator$base"
        val committed = mergeProjectNotes(base, requested, stored)

        assertEquals("B${separator}A", committed)
        assertEquals(committed, mergeProjectNotes(base, requested, committed))
    }

    @Test
    fun deletingAnEarlierDuplicatePreservesTheMatchedFinalBlockOnSaveAndReplay() {
        fun notes(vararg blocks: String) = blocks.joinToString("\n\n---\n\n")
        val base = notes("A", "B", "A", "A")
        val requested = notes("B", "A", "A")
        val current = notes("X", "A", "A", "Y", "A")
        val committed = mergeProjectNotes(base, requested, current)

        assertEquals(notes("X", "A", "Y", "A"), committed)
        assertEquals(committed, mergeProjectNotes(base, requested, committed))
    }

    @Test
    fun deletingTheFirstRepeatedBlockKeepsTheLastOneAfterAnEdit() {
        val separator = "\n\n---\n\n"
        val base = listOf("A", "B", "A").joinToString(separator)
        val kept = listOf("B", "A").joinToString(separator)
        val changed = listOf("A", "X", "A").joinToString(separator)
        val expected = listOf("X", "A").joinToString(separator)
        assertEquals(expected, mergeProjectNotes(base, kept, changed))
        assertEquals(expected, mergeProjectNotes(base, changed, kept))
    }

    @Test
    fun `merge replaces unchanged base with requested notes`() {
        val result =
            mergeProjectNotes(
                baseNotes = "Base",
                requestedNotes = "Local edit",
                currentNotes = "Base",
            )

        assertEquals("Local edit", result)
    }

    @Test
    fun `merge keeps external append when local text was edited`() {
        val result =
            mergeProjectNotes(
                baseNotes = "Base",
                requestedNotes = "Local edit",
                currentNotes = "Base\nVoice note",
            )

        assertEquals("Local edit\nVoice note", result)
    }

    @Test
    fun `merge appends local addition onto externally appended notes`() {
        val result =
            mergeProjectNotes(
                baseNotes = "Base",
                requestedNotes = "Base\nJournal note",
                currentNotes = "Base\nVoice note",
            )

        assertEquals("Base\nVoice note\nJournal note", result)
    }

    @Test
    fun `merge keeps the longer of two overlapping appends`() {
        val shorter = "Base\nFirst addition"
        val longer = "$shorter\nSecond addition"

        assertEquals(longer, mergeProjectNotes("Base", longer, shorter))
        assertEquals(longer, mergeProjectNotes("Base", shorter, longer))
    }

    @Test
    fun `merge keeps both conflicting replacements`() {
        val result =
            mergeProjectNotes(
                baseNotes = "Base",
                requestedNotes = "Local edit",
                currentNotes = "External edit",
            )

        assertEquals("Local edit\n\n---\n\nExternal edit", result)
    }

    @Test
    fun `deleting an existing block preserves a concurrent append`() {
        val separator = "\n\n---\n\n"
        val base = listOf("A", "B").joinToString(separator)
        val current = listOf("A", "B", "C").joinToString(separator)
        assertEquals("A${separator}C", mergeProjectNotes(base, "A", current))
        assertEquals("A${separator}C", mergeProjectNotes(base, current, "A"))
    }

    @Test
    fun `queued deletion keeps the block inserted by a concurrent writer`() {
        val separator = "\n\n---\n\n"
        val queuedBase = "A${separator}B"
        val other = "A${separator}C"
        val stored = mergeProjectNotes("A", queuedBase, other)
        assertEquals("A${separator}C${separator}B", stored)
        assertEquals(other, mergeProjectNotes(queuedBase, "A", stored))
        assertEquals(other, mergeProjectNotes(queuedBase, stored, "A"))
    }

    @Test
    fun `a concurrent edit stays with its original block when another writer deletes it`() {
        val separator = "\n\n---\n\n"
        val base = "A${separator}B"
        val modified = "A${separator}B2"
        assertEquals(modified, mergeProjectNotes(base, "A", modified))
        assertEquals(modified, mergeProjectNotes(base, modified, "A"))
    }

    @Test
    fun `independent block deletions are both applied`() {
        val separator = "\n\n---\n\n"
        val base = listOf("A", "B", "C").joinToString(separator)
        assertEquals("A", mergeProjectNotes(base, "A${separator}B", "A${separator}C"))
    }

    @Test
    fun `concurrent deletions retain the requested occurrence of a repeated block`() {
        val separator = "\n\n---\n\n"

        fun notes(vararg blocks: String) = blocks.joinToString(separator)
        val base = notes("A", "B", "B", "C")
        val requested = notes("A", "B", "C")
        assertEquals(notes("A", "B"), mergeProjectNotes(base, requested, notes("A", "B", "B")))
        assertEquals(notes("A", "B", "C2"), mergeProjectNotes(base, requested, notes("A", "B", "B", "C2")))
        assertEquals(
            notes("B", "A"),
            mergeProjectNotes(notes("A", "B", "A", "C"), notes("B", "A", "C"), notes("A", "B", "A")),
        )
    }

    @Test
    fun `deleting the only block preserves a concurrent addition without a leading separator`() {
        val current = "A\n\n---\n\nC"
        assertEquals("C", mergeProjectNotes("A", "", current))
        assertEquals("C", mergeProjectNotes("A", current, ""))
        assertEquals("A2", mergeProjectNotes("A", "", "A2"))
    }

    @Test
    fun `deleting a block keeps a concurrent line append without restoring the deleted text`() {
        val suffix = "\nVoice note"
        assertEquals(suffix, mergeProjectNotes("Base", "", "Base$suffix"))
        assertEquals(suffix, mergeProjectNotes("Base", "Base$suffix", ""))
        val base = "A\n\n---\n\nB"
        assertEquals("A$suffix", mergeProjectNotes(base, "A", base + suffix))
    }

    @Test
    fun `merge separates concurrent additions from empty notes`() {
        val result =
            mergeProjectNotes(
                baseNotes = "",
                requestedNotes = "Local note",
                currentNotes = "External note",
            )

        assertEquals("Local note\n\n---\n\nExternal note", result)
    }

    @Test
    fun `merge preserves boundary whitespace from concurrent note additions`() {
        val result =
            mergeProjectNotes(
                baseNotes = "",
                requestedNotes = "Beta  ",
                currentNotes = "  Alpha",
            )

        assertEquals("Beta  \n\n---\n\n  Alpha", result)
    }

    @Test
    fun `retrying a merged replacement does not duplicate its note block`() {
        val result =
            mergeProjectNotes(
                baseNotes = "Base",
                requestedNotes = "Local edit",
                currentNotes = "Local edit\n\n---\n\nExternal edit",
            )

        assertEquals("Local edit\n\n---\n\nExternal edit", result)
    }

    @Test
    fun `merge preserves local append when external replacement has a matching suffix`() {
        assertEquals(
            "Hook: 33",
            mergeProjectNotes("Needle: 3", "Needle: 33", "Hook: 3"),
        )
    }

    @Test
    fun `matching concurrent suffix is not proof that the local append was saved`() {
        assertEquals(
            "Base\nExternal addition\nLocal addition\nLocal addition",
            mergeProjectNotes("Base", "Base\nLocal addition", "Base\nExternal addition\nLocal addition"),
        )
    }

    @Test
    fun `retry using the confirmed merged result preserves a later external append`() {
        val committedNotes =
            mergeProjectNotes(
                baseNotes = "Base",
                requestedNotes = "Base\nLocal addition",
                currentNotes = "Base\nExternal addition",
            )
        assertEquals("Base\nExternal addition\nLocal addition", committedNotes)

        val retriedNotes =
            mergeProjectNotes(
                baseNotes = committedNotes,
                requestedNotes = committedNotes,
                currentNotes = "$committedNotes\nLater addition",
            )

        assertEquals("Base\nExternal addition\nLocal addition\nLater addition", retriedNotes)
    }
}
