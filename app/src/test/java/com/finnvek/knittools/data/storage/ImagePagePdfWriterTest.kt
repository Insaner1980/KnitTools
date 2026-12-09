package com.finnvek.knittools.data.storage

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream

class ImagePagePdfWriterTest {
    @Test
    fun `PDF header marks binary data and the first xref entry includes the marker`() {
        val bytes = ByteArrayOutputStream()
        DataOutputStream(bytes).use { ImagePagePdfWriter(it).finish() }
        val pdf = bytes.toString(Charsets.ISO_8859_1.name())
        val lines = pdf.lines()

        assertEquals("%PDF-1.4", lines.first())
        assertTrue(lines[1].startsWith("%"))
        assertTrue(lines[1].drop(1).count { it.code >= 0x80 } >= 4)
        val firstObjectOffset = lines[lines.indexOf("xref") + 3].substringBefore(' ').toInt()
        assertEquals(pdf.indexOf("1 0 obj"), firstObjectOffset)
    }
}
