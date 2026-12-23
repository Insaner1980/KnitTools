package com.finnvek.knittools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import javax.xml.parsers.DocumentBuilderFactory

class PatternReadingAssistanceLocalizationTest {
    @Test
    fun `all supported locales define the complete reading assistance string set`() {
        val baseNames = stringNames("values")

        localeDirectories.forEach { directory ->
            assertEquals("$directory string set differs from base", baseNames, stringNames(directory))
            assertFalse(
                "$directory contains a middle-dot separator",
                ProjectSourceFiles.read(resourcePath(directory)).contains('\u00b7'),
            )
        }
    }

    @Test
    fun `calibration copy keeps the step order and custom label in all app languages`() {
        val defaultResources = ProjectSourceFiles.textResources("values")
        val steps = defaultResources.keys.filter { it.startsWith("pattern_calibration_step_") }
        val labelKeys =
            defaultResources.keys.filter {
                it.startsWith("pattern_calibration_first_") || it.startsWith("pattern_calibration_last_")
            }
        val positionErrors = defaultResources.keys.filter { it.startsWith("pattern_calibration_same_") }
        assertEquals(6, steps.size)
        assertEquals(8, labelKeys.size)
        assertEquals(3, positionErrors.size)
        assertEquals(ProjectSourceFiles.configuredResourceDirectories(), localeDirectories.toSet())
        localeDirectories.forEach { directory ->
            val resources = ProjectSourceFiles.textResources(directory)
            (steps + labelKeys + positionErrors).forEach { key ->
                val value = resources.getValue(key).textContent
                assertTrue("$directory $key is blank", value.isNotBlank())
                if (directory != "values") {
                    val english = defaultResources.getValue(key).textContent
                    assertFalse("$directory $key repeats the English copy", value == english)
                }
                if (key in steps) {
                    assertFalse("$directory $key still uses a fraction for its step", fraction.containsMatchIn(value))
                }
                if (key.endsWith("_custom")) {
                    assertEquals("$directory $key custom name placeholders", 1, customName.findAll(value).count())
                }
            }
        }
    }

    @Test
    fun `retained calibration summaries keep the value and custom label placeholders`() {
        val retainedResources =
            mapOf(
                "pattern_calibration_edit_number" to emptyList(),
                "pattern_calibration_retained_row" to listOf("1"),
                "pattern_calibration_retained_round" to listOf("1"),
                "pattern_calibration_retained_repeat" to listOf("1"),
                "pattern_calibration_retained_custom" to listOf("1", "2"),
            )
        val placeholders = Regex("""%(?:\d+[$])?[-#+ 0,(<]*\d*(?:\.\d+)?[a-zA-Z]""")
        localeDirectories.forEach { directory ->
            val resources = ProjectSourceFiles.textResources(directory)
            retainedResources.forEach { (key, arguments) ->
                val value = resources.getValue(key).textContent
                assertTrue("$directory $key is blank", value.isNotBlank())
                val actual =
                    placeholders
                        .findAll(value)
                        .map { it.value }
                        .sorted()
                        .toList()
                assertEquals("$directory $key", arguments.map { "%$it\$s" }, actual)
            }
        }
    }

    // CPD-OFF: Lokalisaatiotestin XML-fixture pidetaan tarkistuksen yhteydessa.
    private fun stringNames(directory: String): Set<String> {
        val document =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(ProjectSourceFiles.file(resourcePath(directory)).toFile())
        val nodes = document.getElementsByTagName("string")
        return (0 until nodes.length)
            .mapNotNull { index ->
                nodes
                    .item(index)
                    .attributes
                    ?.getNamedItem("name")
                    ?.nodeValue
            }.toSortedSet()
    }

    private fun resourcePath(directory: String) = "app/src/main/res/$directory/pattern_reading_assistance.xml"

    private companion object {
        val fraction = Regex("""\d\s*[/⁄]\s*\d""")
        val customName = Regex("""%1[$]s""")
        val localeDirectories =
            listOf(
                "values",
                "values-fi",
                "values-sv",
                "values-de",
                "values-fr",
                "values-es",
                "values-pt",
                "values-pt-rBR",
                "values-it",
                "values-nb",
                "values-da",
                "values-nl",
                "values-ja",
                "values-ko",
            )
    }
    // CPD-ON
}
