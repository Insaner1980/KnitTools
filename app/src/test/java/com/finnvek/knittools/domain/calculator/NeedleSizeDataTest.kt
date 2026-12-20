package com.finnvek.knittools.domain.calculator

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NeedleSizeDataTest {
    @Test
    fun `JP numbered sizes retain exact Clover diameters instead of nearest metric sizes`() {
        val diameters = listOf(2.1, 2.4, 2.7, 3.0, 3.3, 3.6, 3.9, 4.2, 4.5, 4.8, 5.1, 5.4, 5.7, 6.0, 6.3, 6.6)
        val numbered = NeedleSizeData.sizes.filter { it.japanese != "—" }
        assertEquals(16, numbered.size)
        diameters.forEachIndexed { number, diameter ->
            assertEquals(diameter, numbered.single { it.japanese == number.toString() }.metricMm, 0.0)
        }
        assertEquals("—", NeedleSizeData.sizes.single { it.metricMm == 2.0 }.japanese)
        assertEquals("—", NeedleSizeData.sizes.single { it.metricMm == 4.0 }.japanese)
    }

    @Test
    fun `sizes list is not empty`() {
        assertTrue(NeedleSizeData.sizes.isNotEmpty())
    }

    @Test
    fun `sizes are sorted by metric mm`() {
        val sorted = NeedleSizeData.sizes.sortedBy { it.metricMm }
        assertEquals(sorted, NeedleSizeData.sizes)
    }

    @Test
    fun `covers range from 1_5mm to 25mm`() {
        assertEquals(1.5, NeedleSizeData.sizes.first().metricMm, 0.01)
        assertEquals(25.0, NeedleSizeData.sizes.last().metricMm, 0.01)
    }

    @Test
    fun `search by metric size`() {
        val results = NeedleSizeData.search("4.0")
        assertEquals(1, results.size)
        assertEquals("6", results[0].us)
    }

    @Test
    fun `search accepts decimal comma for metric size`() {
        val results = NeedleSizeData.search("2,5")

        assertTrue(results.any { it.metricMm == 2.5 })
        assertEquals(results, NeedleSizeData.search("2,50"))
        assertEquals(results, NeedleSizeData.search("2.50"))
        assertTrue(NeedleSizeData.search("2,5,0").isEmpty())
    }

    @Test
    fun `trailing decimal zeros match without combining numbered zero sizes`() {
        assertEquals(3.5, NeedleSizeData.search("3,50").single().metricMm, 0.0)
        assertEquals(1.75, NeedleSizeData.search("00").single { it.us == "00" }.metricMm, 0.0)
        assertTrue(NeedleSizeData.search("000").none { it.us == "00" || it.us == "0" })
    }

    @Test
    fun `search by US size`() {
        val results = NeedleSizeData.search("8")
        assertTrue(results.any { it.metricMm == 5.0 })
    }

    @Test
    fun `US 17 uses a metric size listed by the cited Craft Yarn Council reference`() {
        val needle = NeedleSizeData.search("17").single()

        assertEquals(12.5, needle.metricMm, 0.0)
        assertEquals(listOf(needle), NeedleSizeData.search("12,5"))
        assertTrue(NeedleSizeData.search("12.0").isEmpty())
    }

    @Test
    fun `search by UK size`() {
        val results = NeedleSizeData.search("14")
        assertTrue(results.any { it.metricMm == 2.0 })
    }

    @Test
    fun `empty search returns all sizes`() {
        val results = NeedleSizeData.search("")
        assertEquals(NeedleSizeData.sizes.size, results.size)
    }

    @Test
    fun `no match returns empty list`() {
        val results = NeedleSizeData.search("999")
        assertTrue(results.isEmpty())
    }
}
