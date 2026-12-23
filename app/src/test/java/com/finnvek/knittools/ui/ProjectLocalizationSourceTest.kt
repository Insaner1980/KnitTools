package com.finnvek.knittools.ui

import com.finnvek.knittools.ProjectSourceFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ProjectLocalizationSourceTest {
    @Test
    fun `project formats have their required placeholders in every supported locale`() {
        val files = ProjectSourceFiles.localizedStringFiles()

        assertEquals(EXPECTED_LOCALE_DIRECTORIES, files.map { it.parent.fileName.toString() }.toSet())
        files.forEach { file ->
            val source = ProjectSourceFiles.textResources(file.parent.fileName.toString())
            PROJECT_FORMATS.forEach { (name, placeholders) ->
                val value = stringValue(source, name)

                assertEquals("$file has incorrect placeholders for $name", placeholders, formatPlaceholders(value))
                assertFalse("$file has a middle dot in $name", value.contains(MIDDLE_DOT))
            }
        }
    }

    @Test
    fun `placeholder check detects undeclared conversions and skips literal percent escapes`() {
        assertEquals(listOf("%1\$s", "%2\$d"), formatPlaceholders("%2\$d %% %1\$s"))
        assertEquals(listOf("%1\$s", "%2\$f"), formatPlaceholders("%1\$s %2\$f"))
    }

    @Test
    fun `default project formats keep the exact English wording`() {
        val source = ProjectSourceFiles.textResources("values")

        DEFAULT_PROJECT_FORMATS.forEach { (name, expected) ->
            assertEquals("Unexpected default value for $name", expected, stringValue(source, name))
        }
    }

    @Test
    fun `project timestamps delegate older dates to Android without a custom cutoff`() {
        val source = ProjectSourceFiles.read(PROJECT_LIST_ITEM)

        assertTrue(source.contains(".getRelativeTimeSpanString("))
        assertTrue(source.contains("if (now - timestamp in 0 until DateUtils.MINUTE_IN_MILLIS)"))
        assertFalse(source.contains("DateUtils.DAY_IN_MILLIS"))
        assertFalse(source.contains("DateUtils.WEEK_IN_MILLIS"))
        assertFalse(source.contains("formatDateRange("))
        assertFalse(source.contains("LocaleDateFormat"))
    }

    private fun stringValue(
        source: Map<String, org.w3c.dom.Element>,
        name: String,
    ): String =
        source[name]?.takeIf { it.tagName == "string" }?.textContent
            ?: throw AssertionError("Missing string resource: $name")

    private fun formatPlaceholders(value: String): List<String> =
        FORMAT_PLACEHOLDER_REGEX
            .findAll(value)
            .map { it.value }
            .filterNot { it == "%%" }
            .sorted()
            .toList()

    private companion object {
        private const val PROJECT_LIST_ITEM =
            "app/src/main/java/com/finnvek/knittools/ui/components/ProjectCardText.kt"
        private const val MIDDLE_DOT = '\u00b7'

        private val FORMAT_PLACEHOLDER_REGEX =
            Regex("""%%|%(?:\d+\$)?[-#+ 0,(<]*\d*(?:\.\d+)?(?:[tT][a-zA-Z]|[a-zA-Z])""")
        private val EXPECTED_LOCALE_DIRECTORIES =
            setOf(
                "values",
                "values-da",
                "values-de",
                "values-es",
                "values-fi",
                "values-fr",
                "values-it",
                "values-nb",
                "values-nl",
                "values-ja",
                "values-ko",
                "values-pt",
                "values-pt-rBR",
                "values-sv",
            )
        private val PROJECT_FORMATS =
            mapOf(
                "project_updated_format" to listOf("%1\$s"),
                "project_completed_format" to listOf("%1\$s"),
                "project_section_count_format" to listOf("%1\$s", "%2\$d"),
                "project_continue_content_description" to listOf("%1\$s"),
            )
        private val DEFAULT_PROJECT_FORMATS =
            mapOf(
                "project_updated_format" to "Updated %1\$s",
                "project_completed_format" to "Completed %1\$s",
                "project_section_count_format" to "%1\$s %2\$d",
                "project_continue_content_description" to "Continue %1\$s",
            )
    }
}
