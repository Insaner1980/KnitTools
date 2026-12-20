package com.finnvek.knittools.data.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class StorageFileNamesTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test
    fun `timestamped file appends suffix when timestamp name already exists`() {
        val directory = tempDirectory()
        File(directory, "scan_42.jpg").writeText("old")

        val file =
            StorageFileNames.uniqueTimestampedFile(
                directory = directory,
                prefix = "scan_",
                extension = ".jpg",
                timestampMillis = 42L,
            )

        assertEquals("scan_42_1.jpg", file.name)
    }

    @Test
    fun `timestamped file skips existing suffixed names`() {
        val directory = tempDirectory()
        File(directory, "42.jpg").writeText("old")
        File(directory, "42_1.jpg").writeText("older")

        val file =
            StorageFileNames.uniqueTimestampedFile(
                directory = directory,
                prefix = "",
                extension = ".jpg",
                timestampMillis = 42L,
            )

        assertEquals("42_2.jpg", file.name)
    }

    @Test
    fun `timestamped file reserves returned name before next allocation`() {
        val directory = tempDirectory()

        val first = StorageFileNames.uniqueTimestampedFile(directory, "", ".jpg", timestampMillis = 42L)
        assertTrue(first.isFile)
        val second = StorageFileNames.uniqueTimestampedFile(directory, "", ".jpg", timestampMillis = 42L)

        assertEquals("42.jpg", first.name)
        assertEquals("42_1.jpg", second.name)
    }

    private fun tempDirectory(): File = temporaryFolder.newFolder()
}
