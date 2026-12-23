package com.finnvek.knittools

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import javax.xml.parsers.DocumentBuilderFactory

class ProjectYarnUsageContractTest {
    @Test
    fun `schema 24 only adds usage and leaves all sixteen older entities unchanged`() {
        val previous = ProjectSourceFiles.schemaEntities(23)
        val current = ProjectSourceFiles.schemaEntities(24)
        assertEquals(16, previous.size)
        assertEquals(setOf("project_yarn_usage"), current.keys - previous.keys)
        previous.forEach { (table, entity) -> assertEquals(table, entity, current[table]) }
        val usage = current.getValue("project_yarn_usage").toString()
        assertFalse(usage.contains("remaining", ignoreCase = true))
        assertFalse(usage.contains("displayUnit"))
    }

    @Test
    fun `usage resources cover fourteen languages with matching placeholders and no decorative separators`() {
        val resources =
            ProjectSourceFiles.localizedStringFiles().associate { path ->
                val nodes =
                    DocumentBuilderFactory
                        .newInstance()
                        .newDocumentBuilder()
                        .parse(
                            path.toFile(),
                        ).documentElement.childNodes
                path.parent.fileName.toString() to
                    (0 until nodes.length)
                        .mapNotNull { nodes.item(it) as? Element }
                        .filter { it.getAttribute("name").startsWith("yarn_usage_") }
                        .associateBy { it.getAttribute("name") }
            }
        val base = resources.getValue("values")
        assertEquals(14, resources.size)
        assertTrue(base.containsKey("yarn_usage_track"))
        val placeholders = Regex("%[0-9]+\\$[sdf]")

        fun placeholdersIn(text: String) =
            placeholders
                .findAll(text)
                .map(MatchResult::value)
                .sorted()
                .toList()

        resources.forEach { (locale, entries) ->
            assertEquals(locale, base.keys, entries.keys)
            entries.forEach { (name, node) ->
                assertTrue("$locale $name", node.textContent.isNotBlank())
                assertFalse("$locale $name", node.textContent.any { it in "\u00b7\u2013\u2014" })
                if (node.tagName == "string") {
                    assertEquals(
                        "$locale $name",
                        placeholdersIn(base.getValue(name).textContent),
                        placeholdersIn(node.textContent),
                    )
                } else {
                    val children = node.getElementsByTagName("item")
                    val quantities = (0 until children.length).map { children.item(it) as Element }
                    assertEquals(
                        "$locale $name",
                        ProjectSourceFiles.expectedPluralQuantities(locale),
                        quantities.map { it.getAttribute("quantity") }.toSet(),
                    )
                    quantities.forEach { item ->
                        assertEquals(
                            listOf("%1\$s"),
                            placeholdersIn(item.textContent),
                        )
                    }
                }
            }
        }
    }

    @Test
    fun `delete confirmation and button use the same noun in every locale`() {
        val usageNouns =
            mapOf(
                "values" to "usage",
                "values-da" to "forbrugsregistrering",
                "values-de" to "Verbrauch",
                "values-es" to "seguimiento",
                "values-fi" to "seuranta",
                "values-fr" to "suivi",
                "values-it" to "monitoraggio",
                "values-ja" to "使用量の記録",
                "values-ko" to "사용량",
                "values-nb" to "forbrukssporing",
                "values-nl" to "Verbruik",
                "values-pt" to "acompanhamento",
                "values-pt-rBR" to "acompanhamento",
                "values-sv" to "spårning",
            )
        assertEquals(ProjectSourceFiles.configuredResourceDirectories(), usageNouns.keys)
        usageNouns.forEach { (locale, noun) ->
            val strings = ProjectSourceFiles.textResources(locale)
            val word =
                if (locale == "values-ja") {
                    Regex("^${Regex.escape(noun)}を削除")
                } else {
                    Regex("(?<!\\p{L})${Regex.escape(noun)}(?!\\p{L})", RegexOption.IGNORE_CASE)
                }
            listOf("yarn_usage_delete_title", "yarn_usage_delete").forEach { key ->
                assertTrue(
                    "$locale $key must contain the word $noun",
                    word.containsMatchIn(strings.getValue(key).textContent),
                )
            }
        }
    }

    @Test
    fun `usage has no platform entitlement network inventory or file writer`() {
        val source = "app/src/main/java/com/finnvek/knittools/"
        listOf(
            "repository/ProjectYarnUsageRepository.kt",
            "ui/screens/counter/ProjectYarnUsageViewModel.kt",
            "domain/calculator/YarnUsageCalculator.kt",
        ).forEach { path ->
            val text = ProjectSourceFiles.read(source + path)
            assertFalse(
                path,
                Regex(
                    "Firebase|Ravelry|ProManager|quantityInStash|AppFileStorage|java\\.io\\.File",
                ).containsMatchIn(text),
            )
        }
        assertFalse(ProjectSourceFiles.read(source + "ui/screens/counter/ProjectYarnUsageSheet.kt").contains("Dao"))
        assertFalse(ProjectSourceFiles.read(source + "pro/ProState.kt").contains("YARN_USAGE"))
    }
}
