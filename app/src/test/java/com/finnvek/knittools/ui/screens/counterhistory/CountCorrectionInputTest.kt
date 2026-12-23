package com.finnvek.knittools.ui.screens.counterhistory

import com.finnvek.knittools.ProjectSourceFiles
import com.finnvek.knittools.data.local.LinkedCounterDeltas
import com.finnvek.knittools.domain.calculator.ProjectCounterLogic
import com.finnvek.knittools.domain.calculator.parseCountCorrection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.text.NumberFormat
import java.util.Locale

class CountCorrectionInputTest {
    @Test
    fun absoluteInputPreservesMagnitudeAtBothBoundsAndAcrossThousandsSeparators() {
        for (tag in listOf("en", "fi", "sv", "de", "fr", "es", "pt", "pt-BR", "it", "ja", "ko", "nb", "da", "nl")) {
            val locale = Locale.forLanguageTag(tag)
            val format = NumberFormat.getIntegerInstance(locale)
            for (count in listOf(0, 47, 1200, 2_000_000_006, Int.MAX_VALUE)) {
                assertEquals(count, parseCountCorrection(count.toString(), locale))
                assertEquals(count, parseCountCorrection(format.format(count), locale))
            }
            for (invalid in listOf("", "-1", "+9", "2e3", "2147483648", "1.5", "1,5", "4 5", " 123")) {
                assertNull(parseCountCorrection(invalid, locale))
            }
        }
    }

    @Test
    fun everyAppLanguageHasTheCorrectionVocabularyAndPlaceholders() {
        val expected = ProjectSourceFiles.textResources("values").filterKeys { it.startsWith("count_correction_") }
        val placeholders = Regex("%[1-9][0-9]*[$]s")
        assertEquals(17, expected.size)
        for (directory in ProjectSourceFiles.configuredResourceDirectories()) {
            val actual = ProjectSourceFiles.textResources(directory).filterKeys { it.startsWith("count_correction_") }
            assertEquals(directory, expected.keys, actual.keys)
            expected.forEach { (key, value) ->
                val format =
                    placeholders
                        .findAll(value.textContent)
                        .map { it.value }
                        .sorted()
                        .toList()
                val translated =
                    placeholders
                        .findAll(actual.getValue(key).textContent)
                        .map { it.value }
                        .sorted()
                        .toList()
                assertEquals("$directory: $key", format, translated)
            }
        }
    }

    @Test
    fun linkedDeltasSaturateAndCorrectionAssociationUsesTheExistingSnapshot() {
        assertEquals(0, ProjectCounterLogic.countAfterMainCounterDelta(2, -5L))
        assertEquals(Int.MAX_VALUE, ProjectCounterLogic.countAfterMainCounterDelta(Int.MAX_VALUE - 1, 5L))
        val deltas = mapOf(2L to -2, 12L to 1)
        assertEquals(deltas, LinkedCounterDeltas.decode(LinkedCounterDeltas.encode(deltas)))
        val correction = LinkedCounterDeltas.decodeSnapshot(LinkedCounterDeltas.encode(deltas, 3_000_000_000L))
        assertEquals(deltas, correction.deltas)
        assertEquals(3_000_000_000L, correction.photoId)
    }
}
