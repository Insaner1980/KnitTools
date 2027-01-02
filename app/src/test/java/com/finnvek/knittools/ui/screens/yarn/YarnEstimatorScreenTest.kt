package com.finnvek.knittools.ui.screens.yarn

import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.domain.model.YarnEstimate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class YarnEstimatorScreenTest {
    @Test
    fun `localized input retains exact and rounded estimates`() {
        assertEquals(YarnEstimate(2, 200.0, 2.0), calculate("400", "200", "100"))
        assertEquals(YarnEstimate(3, 300.0, 2.25), calculate("450", "200", "100"))
        assertEquals(
            YarnEstimate(3, 301.5, 2.25),
            calculate("450,0", "200,0", "100,5", Locale.forLanguageTag("fi-FI")),
        )
    }

    @Test
    fun `invalid and incomplete text keeps result absent`() {
        for (invalid in listOf("", "-", "1.", "text", "0", "-1", "NaN", "Infinity", "9".repeat(310))) {
            assertNull(calculate(invalid, "200", "100"))
            assertNull(calculate("400", invalid, "100"))
            assertNull(calculate("400", "200", invalid))
        }
    }

    @Test
    fun `parsed calculation overflow is rejected with integer boundary preserved`() {
        assertEquals(
            YarnEstimate(Int.MAX_VALUE, Int.MAX_VALUE.toDouble(), Int.MAX_VALUE.toDouble()),
            calculate("2147483647", "1", "1"),
        )
        assertNull(calculate("2147483647.25", "1", "1"))
        val largeFinite = "1" + "0".repeat(308)
        assertNull(calculate(largeFinite, "0." + "0".repeat(307) + "1", "1"))
        assertEquals(YarnEstimate(1, 1e308, 1.0), calculate("1", "1", largeFinite))
        assertNull(calculate("2", "1", largeFinite))
        assertNull(calculate("0." + "0".repeat(307) + "1", largeFinite, "50"))
    }

    @Test
    fun `small fractional needs preserve useful precision and whole skein purchase amounts`() {
        val small = checkNotNull(calculate("5", "200", "50"))
        val larger = checkNotNull(calculate("650", "200", "50"))
        val finnish = Locale.forLanguageTag("fi-FI")

        assertEquals(YarnEstimate(1, 50.0, 0.025), small)
        assertEquals(YarnEstimate(4, 200.0, 3.25), larger)
        assertEquals("0.025", exactSkeinsText(small.exactSkeins, Locale.US))
        assertEquals("3.25", exactSkeinsText(larger.exactSkeins, Locale.US))
        assertEquals("0,025", exactSkeinsText(small.exactSkeins, finnish))
        assertEquals("3,25", exactSkeinsText(larger.exactSkeins, finnish))
        assertEquals("< 0,001", exactSkeinsText(1e-10, finnish))
        assertEquals("≈ 0.013", exactSkeinsText(0.0126, Locale.US))
        assertNull(exactSkeinsText(2.0, Locale.US))
    }

    @Test
    fun `saved yarn in yards preserves exact skein count near a whole skein`() {
        val card = YarnCard(lengthMeters = "100", weightGrams = "100")
        val prefill = checkNotNull(savedYarnSkeinFields(card, true, Locale.US))

        assertEquals("109", prefill.length)
        val result = calculateYarnEstimate("109.2", prefill.length, prefill.weight, Locale.US, prefill.exactLength)

        assertNotNull(result)
        assertEquals(1, result?.skeinsNeeded)
        assertEquals(2, calculate("109.2", prefill.length, prefill.weight)?.skeinsNeeded)
    }

    @Test
    fun `saved yarn prefill rounds lengths to whole units and preserves grams`() {
        val card = YarnCard(lengthMeters = "200", weightGrams = "100")
        assertEquals("219" to "100", savedYarnFields(card, true, Locale.US))
        assertEquals(
            "241" to "100",
            savedYarnFields(card.copy(lengthMeters = "220"), true, Locale.US),
        )
        assertEquals(
            "221" to "100",
            savedYarnFields(card.copy(lengthMeters = "220.5"), false, Locale.US),
        )
        assertEquals(
            "" to "100",
            savedYarnFields(card.copy(lengthMeters = ""), false, Locale.US),
        )
        assertEquals(
            "1201" to "100,5",
            savedYarnFields(
                YarnCard(lengthMeters = "1200.5", weightGrams = "100.5"),
                false,
                Locale.forLanguageTag("fi"),
            ),
        )
        assertNull(savedYarnSkeinFields(YarnCard(), false, Locale.US))
    }

    @Test
    fun savedWeightCanBeRedisplayedAfterLocaleChange() {
        val fields = requireNotNull(savedYarnSkeinFields(YarnCard(weightGrams = "100,5"), false, Locale.US))
        assertEquals("100.5", fields.weight)
        assertEquals("100,5", displaySkeinWeight(requireNotNull(fields.grams), Locale.GERMANY))
    }

    private fun calculate(
        total: String,
        perSkein: String,
        weight: String,
        locale: Locale = Locale.US,
    ): YarnEstimate? = calculateYarnEstimate(total, perSkein, weight, locale)

    private fun savedYarnFields(
        card: YarnCard,
        useImperial: Boolean,
        locale: Locale,
    ): Pair<String, String>? = savedYarnSkeinFields(card, useImperial, locale)?.let { it.length to it.weight }
}
