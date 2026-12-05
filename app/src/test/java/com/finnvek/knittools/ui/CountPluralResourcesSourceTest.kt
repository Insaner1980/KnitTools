package com.finnvek.knittools.ui

import com.finnvek.knittools.ProjectSourceFiles
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.util.Locale

class CountPluralResourcesSourceTest {
    @Test
    fun `counts use plural resources in every locale`() {
        ProjectSourceFiles.localizedStringFiles().forEach { stringsFile ->
            val strings = ProjectSourceFiles.read(stringsFile)

            COUNT_PLURAL_KEYS.forEach { key ->
                assertTrue("Missing plural $key in $stringsFile", strings.contains("<plurals name=\"$key\""))
                assertFalse("$key string still present in $stringsFile", hasStringResource(strings, key))
            }
        }

        SOURCE_USAGES.forEach { (sourceFile, pluralKey) ->
            assertTrue(
                "$sourceFile must select the quantity-specific resource",
                Regex("""pluralStringResource\s*\(\s*R\.plurals\.$pluralKey""")
                    .containsMatchIn(ProjectSourceFiles.read(sourceFile)),
            )
        }
        val counter =
            ProjectSourceFiles.read(
                "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterScreen.kt",
            )
        assertTrue(counter.contains("mainCounterDeltaText("))
        assertTrue(counter.contains("mainCounterRecoveryText("))
    }

    @Test
    fun `signed counter text preserves the displayed number and unit`() {
        val resources = ProjectSourceFiles.textResources("values")
        for ((key, single, multiple) in listOf(
            Triple("delta_rows", "row", "rows"),
            Triple("delta_rounds", "round", "rounds"),
            Triple("delta_repeats", "repeat", "repeats"),
        )) {
            val items = resources.getValue(key).getElementsByTagName("item")
            val forms =
                (0 until items.length)
                    .map { items.item(it) as Element }
                    .associate { it.getAttribute("quantity") to it.textContent }
            for (count in listOf(-1, 0, 1, 2)) {
                val singular = count == 1 || count == -1
                val format = forms.getValue(if (singular) "one" else "other")
                val expected = (if (count >= 0) "+$count" else "$count") + " " + if (singular) single else multiple
                assertEquals(expected, String.format(Locale.US, format, count))
            }
        }
        assertEquals("+5 motifs", String.format(Locale.US, resources.getValue("delta_custom").textContent, 5, "motifs"))
    }

    private fun hasStringResource(
        strings: String,
        key: String,
    ): Boolean = Regex("""<string\s+name="$key"(\s|>)""").containsMatchIn(strings)

    private companion object {
        val COUNT_PLURAL_KEYS =
            listOf(
                "rows_format",
                "delta_rows",
                "delta_rounds",
                "delta_repeats",
                "delete_photos_confirm",
                "delete_patterns_confirm",
                "complete_n_projects",
                "delete_n_projects",
                "delete_yarn_cards_confirm",
                "stitches_result",
                "relative_time_months_ago",
            )
        val SOURCE_USAGES =
            listOf(
                "app/src/main/java/com/finnvek/knittools/ui/screens/insights/InsightsSections.kt" to
                    "relative_time_months_ago",
                "app/src/main/java/com/finnvek/knittools/ui/screens/library/AllPhotosScreen.kt" to
                    "delete_photos_confirm",
                "app/src/main/java/com/finnvek/knittools/ui/screens/library/SavedPatternsScreen.kt" to
                    "delete_patterns_confirm",
                "app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectListScreen.kt" to
                    "complete_n_projects",
                "app/src/main/java/com/finnvek/knittools/ui/screens/project/ProjectListScreen.kt" to
                    "delete_n_projects",
                "app/src/main/java/com/finnvek/knittools/ui/screens/library/MyYarnScreen.kt" to
                    "delete_yarn_cards_confirm",
                "app/src/main/java/com/finnvek/knittools/ui/screens/caston/CastOnScreen.kt" to
                    "stitches_result",
            )
    }
}
