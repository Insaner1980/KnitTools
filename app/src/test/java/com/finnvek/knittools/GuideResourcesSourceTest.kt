package com.finnvek.knittools

import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.ui.screens.guide.GuideAction
import com.finnvek.knittools.ui.screens.guide.GuideTopic
import com.finnvek.knittools.ui.screens.guide.guideSearchIndex
import com.finnvek.knittools.ui.screens.guide.searchGuide
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

class GuideResourcesSourceTest {
    private fun readGuide(
        directory: String,
        filename: String = "strings_guide.xml",
    ): Map<String, String> {
        val children =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(ProjectSourceFiles.file("app/src/main/res/$directory/$filename").toFile())
                .documentElement.childNodes
        return (0 until children.length)
            .mapNotNull { children.item(it) as? Element }
            .associate { it.getAttribute("name") to it.textContent }
    }

    private val locales =
        listOf("", "-fi", "-sv", "-nb", "-da", "-de", "-nl", "-it", "-es", "-fr", "-pt", "-pt-rBR", "-ja", "-ko")

    private val resources by lazy { readGuide("values") }

    private val resourceNames by lazy {
        R.string::class.java.fields.associate { it.getInt(null) to it.name }
    }

    @Test
    fun `guide resources match the topic and item references`() {
        val guideDirectory = ProjectSourceFiles.file("app/src/main/java/com/finnvek/knittools/ui/screens/guide")
        val source =
            Files.list(guideDirectory).use { files ->
                files
                    .filter {
                        it.toString().endsWith(
                            ".kt",
                        )
                    }.toList()
                    .joinToString("\n") { ProjectSourceFiles.read(it) }
            }
        val navigation =
            ProjectSourceFiles.read(
                ProjectSourceFiles.file("app/src/main/java/com/finnvek/knittools/ui/navigation/GuideNavigation.kt"),
            )
        val referenced =
            Regex(
                """R\.(?:string|array)\.(manual_\w+)""",
            ).findAll(source + navigation).map { it.groupValues[1] }.toSet()
        assertEquals(referenced, resources.keys)
        locales.forEach { locale ->
            val translated = readGuide("values$locale")
            assertEquals(locale, resources.keys, translated.keys)
            translated.forEach { (key, text) ->
                assertTrue("$locale/$key", text.isNotBlank())
                assertEquals("$locale/$key", 0, text.split("**").lastIndex % 2)
                if (key.endsWith("_steps")) {
                    assertTrue("$locale/$key", text.split("\\n").all { it.isNotBlank() })
                    assertTrue("$locale/$key", text.contains("\\n") || key == "manual_stripes_steps")
                }
            }
        }
    }

    @Test
    fun searchMatchesEnglishExamplesAndQuestionsAndIgnoresDiacritics() {
        val labels = resources + readGuide("values", "strings.xml")
        val index = guideSearchIndex { labels.getValue(resourceName(it)) }

        fun hits(query: String) = searchGuide(index, query) { resources.getValue(resourceName(it.title)) }.map { it.id }

        assertTrue("chart" in hits("bottom chart columns"))
        assertTrue("reminder" in hits("41 reminder"))
        assertTrue("pin" in hits("launcher SCREEN"))
        assertTrue("purchases" in hits(resources.getValue("manual_faq_purchases")))
        assertTrue(hits("   ").isEmpty())
        assertTrue(hits("chart nonexistentterm").isEmpty())
        val item = GuideTopic.byId.getValue("chart")
        val french = guideSearchIndex { "Modèle à suivre" }
        assertTrue(item in searchGuide(french, "suivre modele") { "Modèle" })
    }

    private fun readInterface(locale: String) =
        readGuide(locale, "strings.xml") +
            readGuide(locale, "strings_onboarding.xml") +
            readGuide(locale, "pattern_reading_assistance.xml") +
            readGuide(locale, "strings_count_recovery.xml") +
            readGuide(locale, "strings_count_correction.xml") +
            readGuide(locale, "strings_next_step.xml") +
            readGuide(locale, "strings_pattern_straightening.xml")

    @Test
    fun guideActionsMatchTheControlsInEveryLanguage() {
        for (suffix in locales) {
            val locale = "values$suffix"
            val guide = readGuide(locale)
            val ui = readInterface(locale)
            assertFalse(locale, ui.getValue("measure_swatch") == ui.getValue("measurement_measure_gauge"))
            assertGuideLabels(locale, guide, ui)
            assertGaugeTerms(locale, guide, ui)
            val labels = ui + guide
            val index = guideSearchIndex { labels.getValue(resourceName(it)) }
            val title = guide.getValue("manual_cast_title")
            val hits = searchGuide(index, title) { guide.getValue(resourceName(it.title)) }
            assertTrue("$locale: $title", hits.any { it.id == "cast" })
            assertTrue(guide.values.none { "@ info:" in it || "<br>" in it })
        }
    }

    @Test
    fun yarnInstructionsIdentifyTheSameYarnAndPreserveItsNoteInEveryLanguage() {
        for (suffix in locales) {
            val locale = "values$suffix"
            val guide = readGuide(locale)
            val terms = yarnTerms.getValue(suffix)
            if (suffix == "-ja") {
                val ui = readInterface(locale)
                assertTrue(terms.note in ui.getValue("yarn_usage_delete_body"))
                assertTrue(terms.note in ui.getValue("onboarding_pro_retention_project_yarn"))
            }
            for (id in listOf("noconversion", "deleteusage")) {
                val steps = guide.getValue("manual_${id}_steps").split("\\n")
                assertTrue("$locale/$id: tap the yarn name", terms.tapName in steps[2])
                assertTrue("$locale/$id: edit the same yarn", terms.sameYarn in steps[3].substringBefore(". "))
            }
            for (id in listOf("saveyarn", "deleteusage")) {
                val result = guide.getValue("manual_${id}_result")
                assertTrue("$locale/$id: ${terms.note}", result.contains(terms.note, ignoreCase = true))
            }
        }
    }

    @Test
    fun guideUnitsFollowTheTypedNumbersInEveryLanguage() {
        val inputs =
            mapOf(
                "usage" to listOf("200 m", "100 g", "500 g", "350 g"),
                "plan" to listOf("900 m", "800 m", "850 m"),
                "conversion" to listOf("200 m", "100 g"),
                "cast" to listOf("50 cm", "22 / 10 cm"),
                "estimate" to listOf("1250 m", "210 m", "100 g"),
            )
        val withUnit = Regex("""\*\*(\d+)\*\* (/ 10 cm|cm|m|g)(?![A-Za-z0-9/])""")
        for (suffix in locales) {
            val guide = readGuide("values$suffix")
            for ((id, expected) in inputs) {
                val steps = guide.getValue("manual_${id}_steps")
                val actual = withUnit.findAll(steps).map { "${it.groupValues[1]} ${it.groupValues[2]}" }.toList()
                assertEquals("values$suffix/$id", expected, actual)
            }
        }
    }

    @Test
    fun guideResultsKeepTheCalculatedValuesInEveryLanguage() {
        val number = Regex("""\d+(?:[., \u00a0]\d+)?""")
        for (suffix in locales) {
            val guide = readGuide("values$suffix")
            val usesNumericCounts = suffix == "-ja" || suffix == "-ko"
            val skeins = if (usesNumericCounts || suffix.isEmpty()) "5.95" else "5,95"
            val meters =
                when (suffix) {
                    "", "-ja", "-ko" -> "1,260"
                    "-da", "-de", "-nl", "-pt-rBR" -> "1.260"
                    "-fi" -> "1 260"
                    "-fr", "-sv" -> "1\u00a0260"
                    else -> "1260"
                }

            fun checkResult(
                id: String,
                vararg expected: String,
            ) {
                val result = guide.getValue("manual_${id}_result")
                val actual = number.findAll(result).map { it.value }.toList()
                assertEquals("values$suffix/$id", expected.toList(), actual)
            }

            checkResult("plan", "50")
            checkResult("conversion", "50")
            checkResult("cast", "108", "2", "110", "114")
            checkResult("width", "110")
            checkResult("adjust", "115")
            if (usesNumericCounts) {
                checkResult("estimate", skeins, "6", "600", meters, "10")
                checkResult("height", "60", "20")
                checkResult("swatch", "10", "22", "30")
            } else {
                checkResult("estimate", skeins, "600", meters, "10")
                checkResult("height", "20")
                if (suffix == "-fi") {
                    checkResult("swatch", "22", "30")
                } else {
                    checkResult("swatch", "22", "30", "10")
                }
            }
            val estimate = guide.getValue("manual_estimate_result")
            assertTrue("values$suffix/estimate", yarnTerms.getValue(suffix).sixSkeins in estimate)
        }
    }

    private fun assertGaugeTerms(
        locale: String,
        guide: Map<String, String>,
        ui: Map<String, String>,
    ) {
        assertEquals(locale, ui.getValue("measurement_measure_gauge"), guide.getValue("manual_swatch_title"))
        val result = guide.getValue("manual_swatch_result")
        when (locale) {
            "values-fr" -> {
                assertTrue(locale, "densité" in result)
            }

            "values-nl" -> {
                assertTrue(locale, "stekenverhouding" in result)
            }

            "values-pt" -> {
                assertTrue(locale, "tensão" in result)
                for (source in listOf("actual", "pattern")) {
                    for (axis in listOf("stitches", "rows")) {
                        val key = "measurement_${source}_$axis"
                        assertTrue(key, ui.getValue(key).contains("tensão", ignoreCase = true))
                    }
                }
            }

            "values-de" -> {
                assertEquals("Maschen & Breite", ui.getValue("measurement_stitches_width"))
                assertEquals("Reihen & Höhe", ui.getValue("measurement_rows_height"))
            }
        }
    }

    @Test
    fun guideRejectsAnotherValidButtonInPlaceOfRemove() {
        val locale = "values-ja"
        val guide = readGuide(locale)
        val ui = readInterface(locale)
        val stepsResource = "manual_removedoc_steps"
        val remove = ui.getValue("project_documents_remove_action")
        val delete = ui.getValue("delete")
        val wrong = guide.getValue(stepsResource).replaceFirst("**$remove**", "**$delete**")
        assertThrows(AssertionError::class.java) {
            assertGuideLabels(locale, guide + (stepsResource to wrong), ui)
        }
    }

    private fun guideControls(locale: String): Map<String, String> =
        ProjectSourceFiles
            .read("app/src/test/resources/guide-control-labels.txt")
            .lineSequence()
            .filter { it.isNotBlank() && !it.startsWith('#') }
            .filter {
                val key = it.substringBefore(' ')
                '@' !in key || locale.removePrefix("values-") in key.substringAfter('@').split(',')
            }.associate { it.substringBefore(' ').substringBefore('@') to it.substringAfter(' ') }

    private fun assertGuideLabels(
        locale: String,
        guide: Map<String, String>,
        ui: Map<String, String>,
    ) {
        val controls = guideControls(locale)
        val bold = Regex("""\*\*([^*]+)\*\*""")
        val unmapped = guide.filterValues { "**" in it }.keys - controls.keys
        assertTrue("$locale: unmapped guide controls $unmapped", unmapped.isEmpty())
        for ((key, sequence) in controls) {
            val steps = guide.getValue(key).split("\\n")
            val expected = sequence.split(" | ")
            assertEquals("$locale/$key", expected.size, steps.size)
            steps.forEachIndexed { index, text ->
                val location = "$locale/$key step ${index + 1}"
                val labels = bold.findAll(text).map { it.groupValues[1] }.toList()
                val keys = expected[index].split(' ').filterNot { it == "-" }
                assertEquals(location, keys.size, labels.size)
                keys.forEachIndexed { position, control ->
                    if (control != "*") {
                        assertEquals("$location/$control", controlLabel(control, ui, locale), labels[position])
                    }
                }
            }
        }
    }

    private fun controlLabel(
        key: String,
        ui: Map<String, String>,
        locale: String,
    ): String =
        when {
            key.startsWith('=') -> key.drop(1).replace('_', ' ')
            key == "repeating_counter_value_format" -> ui.getValue(key).format(4, 4)
            key == "pro_buy_for_price" -> ui.getValue(key).format(if (locale == "values-de") "…" else "").trim()
            else -> ui.getValue(key)
        }

    @Test
    fun finnishSearchUsesTitlesBodyAndLocalSynonyms() {
        val fi = readGuide("values-fi") + readGuide("values-fi", "strings.xml")
        val index = guideSearchIndex { fi.getValue(resourceName(it)) }
        mapOf(
            "poista ohje" to listOf("collection"),
            "paikallisen sisällön" to listOf("restore"),
            "kaavio aktiivinen alhaalta" to listOf("chart"),
            "KERA   menekki" to listOf("estimate"),
            "sukka" to listOf("repeat", "decrease", "reminder"),
            "kerä" to listOf("estimate", "conversion", "stash"),
            "viiva" to listOf("line", "vertical"),
            "kuva" to listOf("photo", "yarnphoto", "gallery"),
            "puhelimen vaihto" to listOf("backup", "restore"),
            "väärä lukema" to listOf("count", "reset", "undo"),
            "WIDGET" to listOf("pin", "widget"),
            "toisto" to listOf("secondary", "repeat", "section"),
            "kalibroi laskurin sijainnit" to listOf("calibrate"),
        ).forEach { (query, expected) ->
            val hits = searchGuide(index, query) { fi.getValue(resourceName(it.title)) }
            assertTrue(query, hits.map { it.id }.containsAll(expected))
        }
    }

    @Test
    fun `catalogue Pro markers name the matching feature`() {
        val actual =
            GuideTopic.entries
                .flatMap { it.items }
                .mapNotNull { item ->
                    item.proFeature?.let { resourceName(item.result) to it }
                }.toMap()

        assertEquals(
            mapOf(
                "manual_secondary_result" to ProFeature.SECONDARY_COUNTER,
                "manual_up_result" to ProFeature.MULTIPLE_COUNTERS,
                "manual_repeat_result" to ProFeature.MULTIPLE_COUNTERS,
                "manual_stripes_result" to ProFeature.MULTIPLE_COUNTERS,
                "manual_shape_result" to ProFeature.SHAPING_COUNTER,
                "manual_section_result" to ProFeature.REPEAT_SECTION,
                "manual_add_result" to ProFeature.MULTIPLE_COUNTERS,
                "manual_link_result" to ProFeature.MULTIPLE_COUNTERS,
                "manual_many_result" to ProFeature.MULTIPLE_COUNTERS,
                "manual_camera_result" to ProFeature.PATTERN_CAMERA_SCAN,
                "manual_gallery_result" to ProFeature.PATTERN_CAMERA_SCAN,
                "manual_stash_result" to ProFeature.UNLIMITED_YARN,
                "manual_saveyarn_result" to ProFeature.UNLIMITED_YARN,
                "manual_notes_result" to ProFeature.NOTES,
                "manual_photo_result" to ProFeature.PROGRESS_PHOTOS,
                "manual_reminder_result" to ProFeature.ROW_REMINDERS,
                "manual_again_result" to ProFeature.ROW_REMINDERS,
                "manual_graphs_result" to ProFeature.INSIGHTS_CHARTS,
                "manual_streak_result" to ProFeature.STREAK,
                "manual_pin_result" to ProFeature.WIDGET,
                "manual_widget_result" to ProFeature.WIDGET,
                "manual_widgethelp_result" to ProFeature.WIDGET,
            ),
            actual,
        )
    }

    @Test
    fun `guide copy mentioning Pro has feature metadata without catalogue annotations`() {
        resources.filterKeys { it.startsWith("manual_") }.forEach { (name, text) ->
            assertFalse("Catalogue annotation leaked into $name", text.contains("(Pro marker)"))
        }
        GuideTopic.entries.flatMap { it.items }.forEach { item ->
            val title = resourceName(item.title)
            val body = resourceName(item.result)
            val text = resources.getValue(title) + " " + resources.getValue(body)
            if (proWord.containsMatchIn(text) && item.action != GuideAction.OpenPro && item.id != "purchases") {
                assertNotNull("Pro copy needs feature metadata: $body", item.proFeature)
            }
        }
    }

    private fun resourceName(id: Int): String = resourceNames.getValue(id)

    private data class YarnTerms(
        val tapName: String,
        val sameYarn: String,
        val note: String,
        val sixSkeins: String,
    )

    private companion object {
        val yarnTerms =
            mapOf(
                "" to YarnTerms("tap the name", "that same yarn", "project yarn note", "six whole skeins"),
                "-fi" to
                    YarnTerms(
                        "Napauta Lanka-osiossa sen langan nimeä",
                        "saman langan",
                        "lankamuistiinpano",
                        "kuusi kokonaista kerää",
                    ),
                "-sv" to
                    YarnTerms(
                        "Tryck i avsnittet Garn på namnet",
                        "samma garn",
                        "garnanteckning",
                        "sex hela nystan",
                    ),
                "-nb" to YarnTerms("trykker du på navnet", "samme garnet", "garnnotatet", "seks hele nøster"),
                "-da" to YarnTerms("Tryk i afsnittet Garn på navnet", "samme garn", "garnnote", "seks hele nøgler"),
                "-de" to
                    YarnTerms(
                        "Tippe im Bereich Garn auf den Namen",
                        "demselben Garn",
                        "Garnnotiz",
                        "sechs ganze Knäuel",
                    ),
                "-nl" to YarnTerms("Tik bij Garen op de naam", "hetzelfde garen", "garennotitie", "zes hele bollen"),
                "-it" to YarnTerms("tocca il nome", "stesso filato", "nota del filato", "sei gomitoli interi"),
                "-es" to YarnTerms("toca el nombre", "mismo hilo", "nota de hilo", "seis ovillos enteros"),
                "-fr" to YarnTerms("touchez le nom", "même fil", "note de fil", "six pelotes entières"),
                "-pt" to YarnTerms("toque no nome", "mesmo fio", "nota de fio", "seis novelos inteiros"),
                "-pt-rBR" to YarnTerms("toque no nome", "mesmo fio", "nota de fio", "seis novelos inteiros"),
                "-ja" to YarnTerms("名前をタップ", "同じ糸", "プロジェクトの糸のメモ", "6玉"),
                "-ko" to YarnTerms("이름을 누르세요", "같은 실", "실 메모", "6볼"),
            )

        val proWord = Regex("\\bPro\\b")
    }
}
