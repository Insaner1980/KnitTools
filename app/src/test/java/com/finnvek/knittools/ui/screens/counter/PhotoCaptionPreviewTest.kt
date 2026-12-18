package com.finnvek.knittools.ui.screens.counter

import org.junit.Assert.assertEquals
import org.junit.Test

class PhotoCaptionPreviewTest {
    @Test
    fun `partial word is omitted from the two line preview`() {
        val caption = "Ensimmäinen hiha on valmis. Tarkistin vielä kavennukset."
        val end = caption.indexOf("ä kavennukset")
        assertEquals("Ensimmäinen hiha on valmis. Tarkistin…", photoCaptionPreview(caption, end))
    }

    @Test
    fun `whole words fit exactly or end with whitespace`() {
        val caption = "Tarkistin vielä   kavennukset"
        for (end in caption.indexOf("   ")..caption.indexOf("kavennukset")) {
            assertEquals("Tarkistin vielä…", photoCaptionPreview(caption, end))
        }
        assertEquals(caption, photoCaptionPreview(caption, caption.length))
    }

    @Test
    fun `line breaks and accented words preserve complete text segments`() {
        val caption = "Primeira manga\nVerifiquei as diminuições"
        assertEquals("Primeira manga…", photoCaptionPreview(caption, caption.indexOf("fiquei")))
        assertEquals("Primeira manga\nVerifiquei as…", photoCaptionPreview(caption, caption.indexOf("ões")))
    }

    @Test
    fun `unbroken text falls back to native ellipsis instead of an empty preview`() {
        val caption = "neulemallitilkkukavennussilmukkamerkkiohje"
        assertEquals(caption, photoCaptionPreview(caption, 18))
    }
}
