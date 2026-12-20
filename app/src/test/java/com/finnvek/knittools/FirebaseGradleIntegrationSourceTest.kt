package com.finnvek.knittools

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class FirebaseGradleIntegrationSourceTest {
    @Test
    fun `cold startup cannot initialize Firebase or enable automatic crash reports`() {
        val manifest = ProjectSourceFiles.read("app/src/main/AndroidManifest.xml")
        val doc =
            javax.xml.parsers.DocumentBuilderFactory
                .newInstance()
                .newDocumentBuilder()
                .parse(manifest.byteInputStream())

        fun attribute(
            tag: String,
            name: String,
            attribute: String,
        ): String? {
            val nodes = doc.getElementsByTagName(tag)
            return (0 until nodes.length)
                .map { nodes.item(it) as org.w3c.dom.Element }
                .singleOrNull { it.getAttribute("android:name") == name }
                ?.getAttribute(attribute)
        }
        org.junit.Assert.assertEquals(
            "false",
            attribute("meta-data", "firebase_crashlytics_collection_enabled", "android:value"),
        )
        org.junit.Assert.assertEquals(
            "remove",
            attribute("provider", "com.google.firebase.provider.FirebaseInitProvider", "tools:node"),
        )
    }

    @Test
    fun `gradle declares crashlytics bom and stable google services wiring`() {
        val versionCatalog = ProjectSourceFiles.read("gradle/libs.versions.toml")
        val rootBuild = ProjectSourceFiles.read("build.gradle.kts")
        val appBuild = ProjectSourceFiles.read("app/build.gradle.kts")
        val gitignore = ProjectSourceFiles.read(".gitignore")
        val debugFirebaseOptions =
            ProjectSourceFiles.file("app/src/debug/res/values/debug_firebase_options.xml")
        val buildWorkflow = ProjectSourceFiles.read(".github/workflows/build.yml")

        assertTrue(versionCatalog.contains("firebaseBom = \"35.2.0\""))
        assertTrue(versionCatalog.contains("googleServices = \"4.6.0\""))
        assertTrue(versionCatalog.contains("firebase-bom"))
        assertFalse(versionCatalog.contains("firebase-auth"))
        assertFalse(versionCatalog.contains("firebase-functions"))
        assertTrue(versionCatalog.contains("google-services"))
        assertTrue(rootBuild.contains("alias(libs.plugins.google.services) apply false"))
        assertTrue(appBuild.contains("platform(libs.firebase.bom)"))
        assertTrue(appBuild.contains("implementation(libs.firebase.crashlytics)"))
        assertTrue(appBuild.contains("verifyGoogleServicesJson"))
        assertTrue(appBuild.contains("writeGoogleServicesJsonFromEnv"))
        assertGoogleServicesPlaceholderVariants(appBuild)
        assertGoogleServicesTaskWiring(appBuild)
        assertTrue(appBuild.contains("googleServicesPlaceholderJson"))
        assertTrue(appBuild.contains("apply(plugin = \"com.google.gms.google-services\")"))
        assertFalse(appBuild.contains("debugFirebaseArtifactRequested"))
        assertFalse(appBuild.contains("canMaterializeGoogleServicesJson"))
        assertFalse(appBuild.contains("if (canMaterializeGoogleServicesJson)"))
        assertReleaseLintWiring(appBuild)
        assertTrue(appBuild.contains("firebaseConfiguredArtifactTaskNames"))
        assertReleaseArtifactTasks(appBuild)
        assertFalse(appBuild.contains("\"assembleDebug\",\n        \"assembleRelease\""))
        assertTrue(appBuild.contains("outputs.upToDateWhen { targetFile.isFile }"))
        assertTrue(appBuild.contains("KNITTOOLS_GOOGLE_SERVICES_JSON_BASE64"))
        assertTrue(appBuild.contains("Base64.getMimeDecoder().decode(encodedConfig)"))
        assertFalse(appBuild.contains("inputs.property(\"encodedConfig\", encodedConfig.orEmpty())"))
        assertTrue(appBuild.contains("inputs.property(\"encodedConfigPresent\", !encodedConfig.isNullOrBlank())"))
        assertTrue(appBuild.contains("Release Firebase -konfiguraatio ei saa olla paikallinen debug-placeholder."))
        assertTrue(appBuild.contains("inputs.files(rootFile).withPropertyName(\"rootGoogleServicesJsonFile\")"))
        assertTrue(appBuild.contains("inputs.files(targetFile).withPropertyName(\"googleServicesJsonFile\")"))
        assertTrue(appBuild.contains("object GoogleServicesJsonTaskActions"))
        assertTrue(appBuild.contains("tasks.register(\"writeGoogleServicesJsonFromEnv\")"))
        assertTrue(appBuild.contains("tasks.register(\"write\${taskSuffix}GoogleServicesJson\")"))
        assertTrue(appBuild.contains("tasks.register(\"verifyGoogleServicesJson\")"))
        assertTrue(appBuild.contains("GoogleServicesJsonTaskActions.writeFromEnv("))
        assertTrue(appBuild.contains("GoogleServicesJsonTaskActions.writePlaceholder("))
        assertTrue(appBuild.contains("GoogleServicesJsonTaskActions.verify("))
        assertFalse(appBuild.contains("WriteGoogleServicesJsonFromEnvTask : DefaultTask"))
        assertFalse(appBuild.contains("WriteDebugGoogleServicesJsonTask : DefaultTask"))
        assertFalse(appBuild.contains("VerifyGoogleServicesJsonTask : DefaultTask"))
        assertFalse(appBuild.contains("@get:InputFile\n    @get:Optional"))
        assertTrue(appBuild.contains("app/google-services.json"))
        assertTrue(gitignore.contains("app/src/*/google-services.json"))
        assertFalse(Files.exists(debugFirebaseOptions))
        assertFalse(buildWorkflow.contains("Missing KNITTOOLS_GOOGLE_SERVICES_JSON_BASE64 secret"))
        assertFalse(buildWorkflow.contains("secrets.KNITTOOLS_GOOGLE_SERVICES_JSON_BASE64"))
    }

    private fun assertReleaseArtifactTasks(appBuild: String) {
        listOf(
            "assembleRelease",
            "bundleRelease",
            "packageRelease",
            "packageReleaseBundle",
            "packageReleaseUniversalApk",
            "signReleaseBundle",
            "publishRelease",
        ).forEach { taskName ->
            assertTrue(appBuild.contains("\"$taskName\""))
        }
    }

    // Placeholder-config kuuluu vain varianteille, jotka eivät päädy jakeluun.
    // Release-artefaktit nojaavat edelleen verifyGoogleServicesJson-tarkistukseen.
    private fun assertGoogleServicesPlaceholderVariants(appBuild: String) {
        assertTrue(
            appBuild.contains(
                "val googleServicesPlaceholderVariants = " +
                    "listOf(\"debug\", \"benchmarkRelease\", \"nonMinifiedRelease\")",
            ),
        )
        assertTrue(appBuild.contains("layout.projectDirectory.file(\"src/\$variantName/google-services.json\")"))
    }

    private fun assertGoogleServicesTaskWiring(appBuild: String) {
        assertTrue(
            appBuild.contains(
                """
                tasks.configureEach {
                    if (name.startsWith("process") && name.endsWith("GoogleServices")) {
                        val smokeTask =
                            optimizedSmoke &&
                                name in setOf("processBenchmarkReleaseGoogleServices", "processNonMinifiedReleaseGoogleServices")
                        if (!smokeTask) dependsOn(writeGoogleServicesJsonFromEnv)

                        // processBenchmarkReleaseGoogleServices -> benchmarkRelease
                        val variantName =
                            name
                                .removePrefix("process")
                                .removeSuffix("GoogleServices")
                                .replaceFirstChar { it.lowercaseChar() }
                        if (!smokeTask) writeGoogleServicesPlaceholderTasks[variantName]?.let { dependsOn(it) }
                    }

                    if (name in firebaseConfiguredArtifactTaskNames) {
                        dependsOn(verifyGoogleServicesJson)
                        dependsOn(verifyPostHogConfig)
                    }
                }
                """.trimIndent(),
            ),
        )
    }

    private fun assertReleaseLintWiring(appBuild: String) {
        assertTrue(
            appBuild.contains(
                "releaseLintRequested && !appReleaseArtifactsRequested && !firebaseConfigAvailable",
            ),
        )
        assertTrue(appBuild.contains("task.path == \":app:processReleaseGoogleServices\""))
    }

    @Test
    fun `pull request build workflow lets Gradle materialize debug Firebase config`() {
        val buildWorkflow = ProjectSourceFiles.read(".github/workflows/build.yml")

        assertTrue(buildWorkflow.contains("run: ./gradlew assembleDebug"))
        assertFalse(buildWorkflow.contains("Write Firebase Android config"))
        assertFalse(buildWorkflow.contains("app/google-services.json"))
    }

    @Test
    fun `sonar wrapper does not require firebase build artifact config`() {
        val rootBuild = ProjectSourceFiles.read("build.gradle.kts")
        val sonarWrapper = ProjectSourceFiles.read("tools/sonar.ps1")

        assertTrue(rootBuild.contains("dependsOn(\":app:jacocoDebugUnitTestReport\")"))
        assertTrue(sonarWrapper.contains("Command: reports/sonar.txt :: ./gradlew sonar"))
        assertTrue(sonarWrapper.contains("Invoke-ManagedProcess"))
        assertTrue(sonarWrapper.contains("${'$'}gradleArguments = @(\"sonar\", \"--console=plain\")"))
        assertTrue(sonarWrapper.contains("-Arguments ${'$'}gradleArguments"))
        assertTrue(sonarWrapper.contains("-Dsonar.branch.name=${'$'}AnalysisBranch"))
        assertTrue(sonarWrapper.contains("@(\"--branch\", ${'$'}AnalysisBranch)"))
        assertFalse(sonarWrapper.contains("assembleDebug"))
    }
}
