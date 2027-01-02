package com.finnvek.knittools

import com.finnvek.knittools.data.local.KNITTOOLS_DATABASE_VERSION
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.w3c.dom.Element
import java.nio.file.Files
import javax.xml.parsers.DocumentBuilderFactory

class WebPatternLocalizationArchitectureContractTest {
    @Test
    fun `all fourteen locales define complete web pattern copy with matching placeholders`() {
        assertEquals(14, localeDirectories.size)
        val defaultStrings = localizedStrings("values")
        assertEquals("Saved patterns from websites and PDFs", defaultStrings["desc_saved_patterns"])
        assertEquals("No saved patterns yet", defaultStrings["empty_saved_patterns_title"])
        assertEquals(
            "Import a PDF or save a link to a pattern online. No project needed.",
            defaultStrings["empty_saved_patterns_body"],
        )

        localeDirectories.forEach { directory ->
            val strings = localizedStrings(directory)
            localizedContractStringNames.forEach { name ->
                val defaultValue = defaultStrings[name]
                val localizedValue = strings[name]
                assertNotNull("values is missing $name", defaultValue)
                assertNotNull("$directory is missing $name", localizedValue)
                requireNotNull(defaultValue)
                requireNotNull(localizedValue)
                assertTrue("$directory has blank $name", localizedValue.isNotBlank())
                assertEquals(
                    "$directory has different placeholders for $name",
                    placeholders(defaultValue),
                    placeholders(localizedValue),
                )
            }
            sourceNeutralSavedPatternStringNames.forEach { name ->
                assertFalse(
                    "$directory $name must be source-neutral",
                    strings.getValue(name).contains("Ravelry", ignoreCase = true),
                )
            }
        }
    }

    @Test
    fun `web pattern copy avoids decorative separator characters`() {
        localeDirectories.forEach { directory ->
            val strings = localizedStrings(directory)
            localizedContractStringNames.forEach { name ->
                val value = strings[name]
                assertNotNull("$directory is missing $name", value)
                requireNotNull(value)
                forbiddenSeparators.forEach { separator ->
                    assertFalse("$directory $name contains forbidden separator $separator", separator in value)
                }
            }
        }
    }

    @Test
    @Suppress("LongMethod")
    fun `web pattern V1 leaves persistence platform entitlement and backend boundaries unchanged`() {
        val database = ProjectSourceFiles.read(DATABASE)
        val entity = ProjectSourceFiles.read(SAVED_PATTERN_ENTITY)
        val schema = ProjectSourceFiles.read(SCHEMA_24)
        val manifest = ProjectSourceFiles.read(MANIFEST)
        val fileProviderPaths = ProjectSourceFiles.read(FILE_PROVIDER_PATHS)
        val proState = ProjectSourceFiles.read(PRO_STATE)
        val counterRepository = ProjectSourceFiles.read(COUNTER_REPOSITORY)
        val savedPatternCreateSql = roomCreateSql(schema, "saved_patterns")
        val projectDocumentCreateSql = roomCreateSql(schema, "project_documents")

        assertTrue(database.contains("version = KNITTOOLS_DATABASE_VERSION"))
        val currentSchema =
            ProjectSourceFiles.read(
                "app/schemas/com.finnvek.knittools.data.local.KnitToolsDatabase/$KNITTOOLS_DATABASE_VERSION.json",
            )
        assertEquals(
            savedPatternCreateSql.replace("`designerName` TEXT NOT NULL", "`designerName` TEXT"),
            roomCreateSql(currentSchema, "saved_patterns"),
        )
        assertEquals(projectDocumentCreateSql, roomCreateSql(currentSchema, "project_documents"))
        assertTrue(schema.contains("\"version\": 24"))
        assertTrue(schema.contains("\"identityHash\": \"f9a2845195abd670d0bf330708bdcd75\""))
        assertEquals("TEXT", roomTextColumnDefinition(savedPatternCreateSql, "localPdfUri"))
        assertEquals("TEXT NOT NULL", roomTextColumnDefinition(projectDocumentCreateSql, "localPdfUri"))
        assertEquals(savedPatternEntityFields, constructorFields(entity, "data class SavedPatternEntity"))

        assertEquals(
            setOf(
                "android.permission.INTERNET",
                "android.permission.VIBRATE",
            ),
            manifestAttributeValues(manifest, "uses-permission", "name"),
        )
        assertEquals(
            setOf(".MainActivity", ".widget.CounterWidgetReceiver"),
            exportedComponentNames(manifest, exported = "true"),
        )
        assertEquals(
            setOf(
                ".data.storage.LegacyPdfReaderService",
                ".data.storage.SharedPdfReaderService",
                ".widget.CounterWidgetActions",
                ".widget.WidgetCounterLaunchActivity",
                "androidx.core.content.FileProvider",
            ),
            exportedComponentNames(manifest, exported = "false"),
        )
        assertEquals(setOf("", ":shared_pdf", ":legacy_pdf"), manifestAttributeValues(manifest, "service", "process"))
        // Kaksi jakokohdetta: verkko-ohjeen linkki (text/plain) ja ladattu PDF-ohje (application/pdf).
        assertEquals(2, Regex("android.intent.action.SEND").findAll(manifest).count())
        assertEquals(1, Regex("android:mimeType=\"text/plain\"").findAll(manifest).count())
        // Both the SEND filter and the content-only VIEW filter accept PDFs.
        assertEquals(2, Regex("android:mimeType=\"application/pdf\"").findAll(manifest).count())
        assertEquals(
            setOf(
                "progress_photos" to "progress_photos/",
                "pattern_captures" to "pattern_captures/",
            ),
            xmlAttributePairs(fileProviderPaths, "files-path", "name", "path"),
        )

        val metadataOnlyAttachment =
            balancedContentAfter(
                counterRepository,
                "private suspend fun attachMetadataOnlySavedPattern",
                '{',
                '}',
            )
        assertTrue(metadataOnlyAttachment.contains("dao.updatePatternInformation("))
        assertFalse(metadataOnlyAttachment.contains("projectDocumentRepository"))
        val proFeatures = balancedContentAfter(proState, "enum class ProFeature", '{', '}')
        assertFalse(proFeatures.contains("WEB_"))

        // Verkko-ohje avataan alkuperäisellä sivustolla sovelluksen ulkopuolella. Ainoa WebView on
        // Ravelry-selain, jossa Download PDF tallentuu suoraan sovellukseen (config/security-decisions.md).
        val productionSources = sourceFilesUnder("app/src/main/java")
        val ravelryBrowser = productionSources.filter { it.contains("fun RavelryBrowserScreen(") }
        assertEquals(1, ravelryBrowser.size)
        val browserState =
            ProjectSourceFiles.read("app/src/main/java/com/finnvek/knittools/ui/screens/ravelry/RavelryBrowserState.kt")
        // Ravelry-selaimelle sallitaan vain WebView-importit; muut kielletyt riippuvuudet tarkistetaan siltäkin.
        val ravelryBrowserWithoutAllowedImports =
            ravelryBrowser
                .plus(browserState)
                .joinToString("\n")
                .lines()
                .filterNot { line ->
                    line.trim() in
                        setOf(
                            "import android.webkit.WebView",
                            "import android.webkit.WebViewClient",
                            "import androidx.webkit.WebViewCompat",
                            "import androidx.webkit.WebViewFeature",
                        )
                }.joinToString("\n")
        val dependencyAndProductionSources =
            listOf(
                ProjectSourceFiles.read("app/build.gradle.kts"),
                ProjectSourceFiles
                    .read("gradle/libs.versions.toml")
                    .replace(
                        "webkit = { group = \"androidx.webkit\", name = \"webkit\", version.ref = \"webkit\" }",
                        "",
                    ),
            ) + (productionSources - ravelryBrowser.toSet() - browserState) + ravelryBrowserWithoutAllowedImports
        val dependencyAndProductionText = dependencyAndProductionSources.joinToString("\n")
        forbiddenImplementationTokens.forEach { token ->
            assertFalse("Web pattern V1 must not introduce $token", dependencyAndProductionText.contains(token))
        }

        val backendDirectory = "functions/src"
        assertTrue(
            "The retired Functions backend must have no sources",
            Files.notExists(ProjectSourceFiles.file(backendDirectory)) || sourceFilesUnder(backendDirectory).isEmpty(),
        )
    }

    private fun localizedStrings(directory: String): Map<String, String> =
        ProjectSourceFiles
            .textResources(directory)
            .filterValues { it.tagName == "string" }
            .mapValues { (_, resource) -> resource.textContent }

    @Test
    fun reorderedIndexedArgsKeepTheirOriginalTypes() {
        assertEquals(placeholders("%1\$s %2\$d"), placeholders("%2\$d %1\$s"))
        assertFalse(placeholders("%s %d") == placeholders("%d %s"))
    }

    private fun placeholders(value: String): List<String> {
        var ordinaryIndex = 0
        return placeholderRegex
            .findAll(value)
            .filter { it.groupValues[2] !in setOf("%", "n") }
            .map { match ->
                val (explicitIndex, conversion) = match.destructured
                val index = explicitIndex.toIntOrNull() ?: ++ordinaryIndex
                "$index:$conversion"
            }.sorted()
            .toList()
    }

    private fun constructorFields(
        source: String,
        declaration: String,
    ): List<String> =
        Regex("""\bval\s+([A-Za-z][A-Za-z0-9_]*)\s*:""")
            .findAll(balancedContentAfter(source, declaration, '(', ')'))
            .map { it.groupValues[1] }
            .toList()

    private fun roomCreateSql(
        schema: String,
        tableName: String,
    ): String =
        requireNotNull(
            Regex(
                """"tableName"\s*:\s*"${Regex.escape(tableName)}"\s*,\s*"createSql"\s*:\s*"([^"]+)"""",
            ).find(schema),
        ) { "Room schema is missing $tableName" }.groupValues[1]

    private fun roomTextColumnDefinition(
        createSql: String,
        columnName: String,
    ): String =
        requireNotNull(
            Regex("""`${Regex.escape(columnName)}`\s+(TEXT(?:\s+NOT NULL)?)""").find(createSql),
        ) { "Room table is missing $columnName" }.groupValues[1]

    private fun balancedContentAfter(
        source: String,
        marker: String,
        opening: Char,
        closing: Char,
    ): String {
        val markerIndex = source.indexOf(marker)
        require(markerIndex >= 0) { "Source is missing $marker" }
        val start = source.indexOf(opening, markerIndex)
        require(start >= 0) { "Source is missing $opening after $marker" }
        var depth = 0
        for (index in start until source.length) {
            when (source[index]) {
                opening -> {
                    depth += 1
                }

                closing -> {
                    depth -= 1
                    if (depth == 0) return source.substring(start + 1, index)
                }
            }
        }
        error("Source has an unbalanced $opening after $marker")
    }

    private fun manifestAttributeValues(
        manifest: String,
        elementName: String,
        attributeName: String,
    ): Set<String> {
        val document =
            DocumentBuilderFactory
                .newInstance()
                .apply { isNamespaceAware = true }
                .newDocumentBuilder()
                .parse(manifest.byteInputStream())
        val nodes = document.getElementsByTagName(elementName)
        return (0 until nodes.length).mapTo(mutableSetOf()) { index ->
            (nodes.item(index) as Element).getAttributeNS(ANDROID_NAMESPACE, attributeName)
        }
    }

    private fun exportedComponentNames(
        manifest: String,
        exported: String,
    ): Set<String> {
        val document =
            DocumentBuilderFactory
                .newInstance()
                .apply { isNamespaceAware = true }
                .newDocumentBuilder()
                .parse(manifest.byteInputStream())
        return componentElements
            .flatMap { elementName ->
                val nodes = document.getElementsByTagName(elementName)
                (0 until nodes.length).mapNotNull { index ->
                    val element = nodes.item(index) as Element
                    element
                        .takeIf { it.getAttributeNS(ANDROID_NAMESPACE, "exported") == exported }
                        ?.getAttributeNS(ANDROID_NAMESPACE, "name")
                }
            }.toSet()
    }

    private fun xmlAttributePairs(
        xml: String,
        elementName: String,
        firstAttribute: String,
        secondAttribute: String,
    ): Set<Pair<String, String>> {
        val document =
            DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(xml.byteInputStream())
        val nodes = document.getElementsByTagName(elementName)
        return (0 until nodes.length).mapTo(mutableSetOf()) { index ->
            val element = nodes.item(index) as Element
            element.getAttribute(firstAttribute) to element.getAttribute(secondAttribute)
        }
    }

    private fun sourceFilesUnder(relativePath: String): List<String> {
        val root = ProjectSourceFiles.file(relativePath)
        return Files.walk(root).use { paths ->
            paths
                .filter(Files::isRegularFile)
                .filter { path -> path.toString().endsWith(".kt") || path.toString().endsWith(".ts") }
                .map { path -> ProjectSourceFiles.read(path) }
                .toList()
        }
    }

    private companion object {
        private const val DATABASE =
            "app/src/main/java/com/finnvek/knittools/data/local/KnitToolsDatabase.kt"
        private const val SAVED_PATTERN_ENTITY =
            "app/src/main/java/com/finnvek/knittools/data/local/SavedPatternEntity.kt"
        private const val SCHEMA_24 =
            "app/schemas/com.finnvek.knittools.data.local.KnitToolsDatabase/24.json"
        private const val MANIFEST = "app/src/main/AndroidManifest.xml"
        private const val FILE_PROVIDER_PATHS = "app/src/main/res/xml/file_paths.xml"
        private const val PRO_STATE = "app/src/main/java/com/finnvek/knittools/pro/ProState.kt"
        private const val COUNTER_REPOSITORY =
            "app/src/main/java/com/finnvek/knittools/repository/CounterRepository.kt"
        private const val ANDROID_NAMESPACE = "http://schemas.android.com/apk/res/android"

        private val localeDirectories = ProjectSourceFiles.configuredResourceDirectories()

        private val webPatternStringNames =
            setOf(
                "web_pattern_add",
                "web_pattern_label",
                "web_pattern_title_label",
                "web_pattern_designer_label",
                "web_pattern_url_label",
                "web_pattern_website_label",
                "web_pattern_edit",
                "web_pattern_edit_title",
                "web_pattern_delete",
                "web_pattern_delete_confirm_title",
                "web_pattern_delete_confirm_message",
                "web_pattern_attach",
                "web_pattern_replace_confirm_title",
                "web_pattern_replace_confirm_message",
                "web_pattern_open_website",
                "web_pattern_open_website_description",
                "web_pattern_attach_description",
                "web_pattern_shared_link",
                "web_pattern_confirm_details",
                "web_pattern_error_title_required",
                "web_pattern_error_title_too_long",
                "web_pattern_error_url_required",
                "web_pattern_error_url_invalid",
                "web_pattern_error_url_web_only",
                "web_pattern_http_warning",
                "web_pattern_already_saved",
                "web_pattern_save_failed",
                "web_pattern_update_failed",
                "web_pattern_review_changes",
                "web_pattern_review_message",
                "web_pattern_draft_value",
                "web_pattern_saved_value",
                "web_pattern_empty_value",
                "web_pattern_delete_failed",
                "web_pattern_open_failed",
                "web_pattern_no_browser",
                "web_pattern_offline_note",
                "web_pattern_unlink_title",
                "web_pattern_unlink_body",
                "web_pattern_unlink_confirm",
                "web_pattern_keep_current_draft",
                "web_pattern_use_shared_link",
                "web_pattern_discard_current_draft",
                "web_pattern_share_ambiguous",
                "web_pattern_project_unavailable",
            )
        private val sourceNeutralSavedPatternStringNames =
            setOf(
                "desc_saved_patterns",
                "empty_saved_patterns_title",
                "empty_saved_patterns_body",
                "library_choose_pdf_file",
            )
        private val localizedContractStringNames = webPatternStringNames + sourceNeutralSavedPatternStringNames

        private val savedPatternEntityFields =
            listOf(
                "id",
                "source",
                "ravelryPatternId",
                "name",
                "designerName",
                "thumbnailUrl",
                "difficulty",
                "gaugeStitches",
                "gaugeRows",
                "needleSize",
                "yarnWeight",
                "yardage",
                "availability",
                "originalUrl",
                "canonicalUrl",
                "localPdfUri",
                "isAvailableOffline",
                "savedAt",
                "updatedAt",
                "lastSyncedAt",
            )

        private val placeholderRegex = Regex("""%(?:(\d+)\$)?([a-zA-Z%])""")
        private val forbiddenSeparators = setOf("\u00B7", "\u2013", "\u2014")
        private val componentElements = listOf("activity", "activity-alias", "service", "receiver", "provider")
        private val forbiddenImplementationTokens =
            setOf(
                "android.webkit.WebView",
                "androidx.webkit",
                "org.jsoup",
                "com.google.mlkit",
                "firebase-ai",
                "generativeai",
            )
    }
}
