package com.finnvek.knittools.data.storage

import kotlinx.coroutines.CancellationException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException

class PatternDocumentFilesTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun `safe PDF name removes path segments and control characters`() {
        val name = PatternDocumentFiles.safePdfFileName("../folder\\evil\u0000 name")

        assertEquals("evil name.pdf", name)
        assertFalse(name.contains('/'))
        assertFalse(name.contains('\\'))
        assertFalse(name.contains(".."))
    }

    @Test
    fun `safe PDF name falls back for blank names`() {
        val name = PatternDocumentFiles.safePdfFileName("   ", "pattern")

        assertEquals("pattern.pdf", name)
    }

    @Test
    fun `safe PDF name truncates very long names`() {
        val name = PatternDocumentFiles.safePdfFileName("${"a".repeat(300)}.pdf")

        assertEquals("${"a".repeat(176)}.pdf", name)
        assertTrue(name.length <= 180)
    }

    @Test
    fun `safe PDF name normalizes uppercase extension`() {
        assertEquals("Pattern.pdf", PatternDocumentFiles.safePdfFileName("Pattern.PDF"))
    }

    @Test
    fun `safe PDF name avoids reserved device names`() {
        assertEquals("CON_.pdf", PatternDocumentFiles.safePdfFileName("CON.pdf"))
        assertEquals("com1_.txt.pdf", PatternDocumentFiles.safePdfFileName("com1.txt"))
        assertEquals("CON_.notes.pdf", PatternDocumentFiles.safePdfFileName("CON.notes.pdf"))
    }

    @Test
    fun `write unique PDF does not overwrite an existing file`() {
        val directory = tempDirectory()
        val existing = File(directory, "pattern.pdf").apply { writeText("old") }

        val written =
            PatternDocumentFiles.writeUniquePdfOrThrow(directory, "pattern.pdf") { file ->
                file.writeText("new")
            }

        assertEquals("old", existing.readText())
        assertEquals("pattern-1.pdf", written.name)
        assertEquals("new", written.readText())
    }

    @Test
    fun `write unique PDF keeps duplicate suffix inside max file name length`() {
        val directory = tempDirectory()
        val existingName = "${"a".repeat(176)}.pdf"
        File(directory, existingName).writeText("old")

        val written =
            PatternDocumentFiles.writeUniquePdfOrThrow(directory, "${"a".repeat(300)}.pdf") { file ->
                file.writeText("new")
            }

        assertEquals("${"a".repeat(174)}-1.pdf", written.name)
        assertTrue(written.name.length <= 180)
    }

    @Test
    fun `write unique PDF uses another name when target is created during write`() {
        val directory = tempDirectory()
        val target = File(directory, "pattern.pdf")

        val written =
            PatternDocumentFiles.writeUniquePdfOrThrow(directory, "pattern.pdf") { file ->
                target.writeText("raced")
                file.writeText("new")
            }

        assertEquals("pattern-1.pdf", written.name)
        assertEquals("raced", target.readText())
        assertEquals("new", written.readText())
    }

    @Test
    fun `failed and cancelled PDF writes propagate the failure and remove the temporary file`() {
        val directory = tempDirectory()

        val failures = listOf(IOException("copy failed"), IllegalStateException("copy failed"), CancellationException())
        for (failure in failures) {
            val thrown =
                assertThrows(failure.javaClass) {
                    PatternDocumentFiles.writeUniquePdfOrThrow(directory, "broken.pdf") { file ->
                        file.writeText("partial")
                        throw failure
                    }
                }
            assertSame(failure, thrown)
            assertTrue(requireNotNull(directory.listFiles()).isEmpty())
        }
    }

    @Test
    fun `first unassigned PDF write removes interrupted copies and keeps live writes`() {
        val directory = temporaryFolder.newFolder("pattern_pdfs", "0")
        val interrupted = File(directory, "interrupted123.tmp").apply { writeText("partial") }
        val saved = File(directory, "saved.pdf").apply { writeText("saved") }

        val first =
            PatternDocumentFiles.writeUniquePdfOrThrow(directory, "first.pdf") { activeCopy ->
                assertFalse(interrupted.exists())
                val second =
                    PatternDocumentFiles.writeUniquePdfOrThrow(directory, "second.pdf") { it.writeText("second") }
                assertEquals("second", second.readText())
                assertTrue(activeCopy.isFile)
                activeCopy.writeText("first")
            }

        assertEquals("first", first.readText())
        assertEquals("saved", saved.readText())
    }

    @Test
    fun `bounded PDF copy accepts the limit and rejects the next byte`() {
        val directory = tempDirectory()
        val accepted = File(directory, "accepted.tmp")
        val rejected = File(directory, "rejected.tmp")

        assertEquals(
            3L,
            PatternDocumentFiles.copyBounded(
                input = ByteArrayInputStream(byteArrayOf(1, 2, 3)),
                target = accepted,
                maxBytes = 3L,
            ),
        )
        assertEquals(listOf<Byte>(1, 2, 3), accepted.readBytes().toList())
        try {
            PatternDocumentFiles.copyBounded(
                input = ByteArrayInputStream(byteArrayOf(1, 2, 3, 4)),
                target = rejected,
                maxBytes = 3L,
            )
            throw AssertionError("Expected the PDF copy limit to reject excess bytes")
        } catch (_: IOException) {
            // Odotettu raja suojaa levytilareservia.
        }
    }

    private fun tempDirectory(): File = temporaryFolder.newFolder()
}
