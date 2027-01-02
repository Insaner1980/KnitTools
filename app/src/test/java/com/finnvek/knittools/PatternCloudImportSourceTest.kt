package com.finnvek.knittools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PatternCloudImportSourceTest {
    @Test
    fun `drive and dropbox import stays on the existing open document path`() {
        val picker = ProjectSourceFiles.read(PATTERN_PICKER_SHEET)
        val viewModel = ProjectSourceFiles.read(COUNTER_VIEW_MODEL)

        assertTrue(picker.contains("ActivityResultContracts.OpenDocument()"))
        assertTrue(
            ProjectSourceFiles.read(PDF_STORAGE).contains(
                "takePersistableUriPermission(sourceUri, Intent.FLAG_GRANT_READ_URI_PERMISSION)",
            ),
        )
        assertTrue(viewModel.contains("resolvePatternName(sourceUri, name)"))
        assertTrue(picker.contains("private const val PATTERN_PDF_MIME_TYPE = \"application/pdf\""))
        assertTrue(picker.contains("private fun pdfMimeTypes(): Array<String> = arrayOf(PATTERN_PDF_MIME_TYPE)"))
        assertTrue(picker.contains("pendingDocumentProjectId = owner"))
        assertTrue(picker.contains("openDocumentLauncher.launch(pdfMimeTypes())"))
        assertTrue(picker.contains("openDeviceFiles = openPdfDocumentPicker"))
        assertTrue(picker.contains("openCloudProviderFiles = openPdfDocumentPicker"))
        assertTrue(picker.contains("R.string.pattern_picker_import_cloud_pdf"))
        assertTrue(picker.contains("onDocumentSelected(uri, \"\", owner)"))
        assertTrue(picker.contains("owner == currentProjectId"))

        listOf("OAuth", "oauth", "DropboxClient", "DriveScopes", "GoogleSignIn", "accessToken").forEach { token ->
            assertFalse("Pattern picker must not add provider-specific auth: $token", picker.contains(token))
        }
    }

    @Test
    fun `pattern import releases persisted document permission after internal copy`() {
        listOf(COUNTER_VIEW_MODEL, INCOMING_PDF_VIEW_MODEL).forEach { path ->
            val owner = ProjectSourceFiles.read(path)
            val access = owner.indexOf("withPickedPdfReadAccess(")
            assertTrue(path, access >= 0)
            val body = owner.substring(access).substringBefore("\n                }")
            assertTrue(path, body.contains("copyPdfToInternal(") || body.contains("receiveCopy("))
        }
        val storage = ProjectSourceFiles.read(PDF_STORAGE).substringAfter("fun <T> withPickedPdfReadAccess(")
        val copyIndex = storage.indexOf("return copy()")
        val finallyIndex = storage.indexOf("} finally {", copyIndex)
        assertTrue(copyIndex >= 0)
        assertTrue(finallyIndex > copyIndex)
        val start = storage.indexOf('{', finallyIndex)
        var depth = 1
        val end =
            (start + 1 until storage.length).first { index ->
                when (storage[index]) {
                    '{' -> depth++
                    '}' -> depth--
                }
                depth == 0
            }
        val release =
            Regex("""releasePersistableUriPermission\(\s*sourceUri,\s*Intent\.FLAG_GRANT_READ_URI_PERMISSION,?\s*\)""")
        assertTrue(
            "The copy's finally body must release the acquired grant",
            release.containsMatchIn(storage.substring(start, end)),
        )
    }

    @Test
    fun `drive and dropbox import copy is localized`() {
        val englishStrings = ProjectSourceFiles.read(STRINGS)

        assertTrue(englishStrings.contains("Drive or Dropbox"))
        ProjectSourceFiles.localizedStringFiles().forEach { file ->
            val text = ProjectSourceFiles.read(file)
            val value = stringValue(text, "pattern_picker_import_cloud_pdf")
            assertNotNull("$file missing pattern_picker_import_cloud_pdf", value)
            assertFalse("$file has blank pattern_picker_import_cloud_pdf", value.isNullOrBlank())
        }
    }

    @Test
    fun `drive and dropbox import does not add provider dependencies`() {
        val buildText =
            listOf(ROOT_BUILD, SETTINGS, APP_BUILD, VERSION_CATALOG)
                .joinToString(separator = "\n") { ProjectSourceFiles.read(it).lowercase() }
        val forbidden =
            listOf(
                "com.dropbox",
                "dropbox-core-sdk",
                "google-api-services-drive",
                "google-auth-library",
                "com.google.api.services.drive",
            )
        val offenders = forbidden.filter(buildText::contains)

        assertTrue("Provider-specific dependencies were added: $offenders", offenders.isEmpty())
    }

    private fun stringValue(
        text: String,
        key: String,
    ): String? {
        val pattern = Regex("""<string\s+name="$key"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        return pattern.find(text)?.groupValues?.get(1)
    }

    private companion object {
        const val PATTERN_PICKER_SHEET =
            "app/src/main/java/com/finnvek/knittools/ui/screens/pattern/PatternPickerSheet.kt"
        const val PDF_STORAGE =
            "app/src/main/java/com/finnvek/knittools/data/storage/PatternDocumentStorage.kt"
        const val INCOMING_PDF_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/navigation/IncomingPdfViewModel.kt"
        const val COUNTER_VIEW_MODEL =
            "app/src/main/java/com/finnvek/knittools/ui/screens/counter/CounterViewModel.kt"
        const val STRINGS = "app/src/main/res/values/strings.xml"
        const val ROOT_BUILD = "build.gradle.kts"
        const val SETTINGS = "settings.gradle.kts"
        const val APP_BUILD = "app/build.gradle.kts"
        const val VERSION_CATALOG = "gradle/libs.versions.toml"
    }
}
