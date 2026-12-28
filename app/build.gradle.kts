import com.android.aapt.Resources
import com.android.build.api.artifact.SingleArtifact
import com.android.build.api.variant.BuildConfigField
import com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension
import com.google.gms.googleservices.GoogleServicesTask
import groovy.json.JsonException
import groovy.json.JsonSlurper
import org.gradle.api.GradleException
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.logging.Logging
import org.gradle.api.services.BuildService
import org.gradle.api.services.BuildServiceParameters
import org.gradle.testing.jacoco.tasks.JacocoReport
import java.io.File
import java.io.OutputStream
import java.io.StringReader
import java.nio.channels.FileChannel
import java.nio.file.FileAlreadyExistsException
import java.nio.file.Files
import java.nio.file.StandardOpenOption
import java.security.MessageDigest
import java.util.Base64
import java.util.HexFormat
import java.util.Properties
import java.util.UUID
import java.util.concurrent.TimeUnit
import java.util.jar.JarFile

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.hilt)
    alias(libs.plugins.owasp.dependency.check)
    alias(libs.plugins.baselineprofile)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.dependency.analysis)
    alias(libs.plugins.detekt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.stability.analyzer)
    jacoco
}

abstract class AppBuildLock :
    BuildService<AppBuildLock.Parameters>,
    AutoCloseable {
    interface Parameters : BuildServiceParameters {
        val lockFile: RegularFileProperty
    }

    private var channel: FileChannel? = null

    @Synchronized
    fun acquire() {
        if (channel != null) return
        val path =
            parameters.lockFile
                .get()
                .asFile
                .toPath()
        Files.createDirectories(path.parent)
        val opened = FileChannel.open(path, StandardOpenOption.CREATE, StandardOpenOption.WRITE)
        try {
            if (opened.tryLock() == null) {
                Logging
                    .getLogger(AppBuildLock::class.java)
                    .lifecycle("Waiting for another KnitTools build in this checkout.")
                val waitStarted = System.nanoTime()
                while (opened.tryLock() == null) {
                    if (System.nanoTime() - waitStarted >= TimeUnit.MINUTES.toNanos(20)) {
                        throw GradleException("Another KnitTools build still holds the checkout lock after 20 minutes.")
                    }
                    Thread.sleep(250L)
                }
            }
            channel = opened
        } catch (failure: Exception) {
            opened.close()
            throw failure
        }
    }

    override fun close() {
        channel?.close()
    }
}

val appBuildLock =
    gradle.sharedServices.registerIfAbsent("knitToolsAppBuildLock", AppBuildLock::class) {
        parameters.lockFile.set(rootProject.layout.projectDirectory.file(".gradle/knittools-app-build.lock"))
    }
tasks.configureEach {
    if (name == "help") return@configureEach
    val lock = appBuildLock
    usesService(lock)
    // Take the lock before Gradle can restore or remove task outputs.
    onlyIf {
        lock.get().acquire()
        true
    }
}

composeStabilityAnalyzer {
    stabilityConfigurationFiles.add(
        rootProject.layout.projectDirectory.file("stability_config.conf"),
    )
}

val releaseSigningEnvPrefix = "KNITTOOLS" // Change to your app name, e.g. "KNITTOOLS"
val debugCredentialsFile = rootProject.layout.projectDirectory.file("debug.credentials.properties")
val debugCredentialsText = providers.fileContents(debugCredentialsFile).asText.orElse("")
val googleServicesJsonConfigFile = layout.projectDirectory.file("google-services.json")
val posthogProjectToken =
    providers
        .environmentVariable("KNITTOOLS_POSTHOG_PROJECT_TOKEN")
        .orElse(
            providers
                .fileContents(
                    rootProject.layout.projectDirectory.file("posthog.properties"),
                ).asText
                .orElse("")
                .map { text ->
                    Properties().apply { StringReader(text).use { load(it) } }.getProperty("projectToken", "")
                },
        ).map(String::trim)
val posthogTokenValid = posthogProjectToken.map { it.matches(Regex("phc_[A-Za-z0-9]+")) }

val baseApplicationId = "com.finnvek.knittools"

val playCommands =
    gradle.startParameter.taskNames
        .map { it.substringAfterLast(':') }
        .toSet()
val alphaBundle = "bundleAlpha" in playCommands
val productionBundle = "bundleProduction" in playCommands
val playVersion = gradle.startParameter.projectProperties["knittools.versionCode"]?.toIntOrNull()
check("knittools.closedTestVersionCode" !in gradle.startParameter.projectProperties) {
    "Retired Alpha flag. Use :app:bundleAlpha or :app:bundleProduction with -Pknittools.versionCode=N."
}
check(!alphaBundle || !productionBundle) { "Build Alpha and Production separately." }
val verifyBundle = "verifyAlphaBundle" in playCommands || "verifyProductionBundle" in playCommands
if (alphaBundle || productionBundle || verifyBundle) {
    check(playVersion != null && playVersion in 1..2_100_000_000) { "Supply -Pknittools.versionCode=N." }
}

// Erillinen, verkkoluvaton testipaketti laitetesteille, jotka tyhjentävät tietokannan tai ohjaavat Pro-tilaa.
// Use -Pknittools.isolatedTest=activepolicy|notes|onboarding for isolated debug builds.
val optimizedSmoke = providers.gradleProperty("knittools.optimizedSmoke").orNull == "true"
val isolatedProfileVariants = setOf("benchmarkRelease", "nonMinifiedRelease")
// The connected test entry points must keep their fixtures out of the normal app.
val connectedDebugTestTaskNames = setOf("connectedAndroidTest", "connectedDebugAndroidTest", "connectedCheck")
val runsConnectedDebugTests =
    gradle.startParameter.taskNames.any {
        it.removePrefix(":").removePrefix("app:") in connectedDebugTestTaskNames
    }
val isolatedTestProfile: String? =
    providers.gradleProperty("knittools.isolatedTest").orNull ?: "activepolicy".takeIf { runsConnectedDebugTests }
val isolatedTestPackageSuffix: String? =
    when (isolatedTestProfile) {
        null -> {
            null
        }

        "activepolicy" -> {
            ".activepolicytest"
        }

        "notes" -> {
            ".notestest"
        }

        "onboarding" -> {
            ".onboardingpreview"
        }

        else -> {
            error(
                "Tuntematon knittools.isolatedTest=$isolatedTestProfile (sallitut: activepolicy, notes, onboarding)",
            )
        }
    }
val isolatedTestManifest = layout.projectDirectory.file("src/isolatedTest/AndroidManifest.xml")
if (isolatedTestProfile != null) {
    layout.buildDirectory.set(layout.projectDirectory.dir("build/$isolatedTestProfile"))
}

// Variantit, jotka eivät päädy jakeluun ja joille riittää paikallinen placeholder-config.
// benchmarkRelease ja nonMinifiedRelease tulevat baselineprofile-pluginista.
val googleServicesPlaceholderVariants = listOf("debug", "benchmarkRelease", "nonMinifiedRelease")

fun googleServicesJsonFileFor(variantName: String) =
    layout.projectDirectory.file("src/$variantName/google-services.json")

val googleServicesJsonBase64EnvVar = "KNITTOOLS_GOOGLE_SERVICES_JSON_BASE64"
val googleServicesJsonBase64Env = providers.environmentVariable(googleServicesJsonBase64EnvVar)
val googleServicesPlaceholderJson =
    """
    {
      "project_info": {
        "project_number": "123456789012",
        "project_id": "knittools-local-debug",
        "storage_bucket": "knittools-local-debug.appspot.com"
      },
      "client": [
        {
          "client_info": {
            "mobilesdk_app_id": "1:123456789012:android:0000000000000000",
            "android_client_info": {
              "package_name": "com.finnvek.knittools"
            }
          },
          "oauth_client": [],
          "api_key": [
            {
              "current_key": "debug-placeholder-api-key"
            }
          ],
          "services": {
            "appinvite_service": {
              "other_platform_oauth_client": []
            }
          }
        }
      ],
      "configuration_version": "1"
    }
    """.trimIndent()

apply(plugin = "com.google.gms.google-services")
apply(plugin = "com.google.firebase.crashlytics")

gradle.projectsEvaluated {
    // Use the same file for release admission and resource generation.
    tasks.withType<GoogleServicesTask>().matching { it.name == "processReleaseGoogleServices" }.configureEach {
        googleServicesJsonFiles.set(listOf(googleServicesJsonConfigFile.asFile))
    }
}

object GoogleServicesJsonTaskActions {
    private const val PLACEHOLDER_API_KEY = "debug-placeholder-api-key"

    fun writeFromEnv(
        targetFile: File,
        envName: String,
        encodedConfig: String?,
        applicationId: String,
    ) {
        if (targetFile.isFile) {
            return
        }

        val encodedConfig = encodedConfig?.takeIf { it.isNotBlank() } ?: return
        val decodedConfig =
            try {
                Base64.getMimeDecoder().decode(encodedConfig)
            } catch (exception: IllegalArgumentException) {
                throw GradleException(
                    "$envName ei ole kelvollinen Base64-koodattu google-services.json.",
                    exception,
                )
            }

        val config = decodedConfig.toString(Charsets.UTF_8)
        if (config.contains(PLACEHOLDER_API_KEY) || !hasRequiredFields(config, applicationId)) {
            throw GradleException(
                "$envName ei sisällä kelvollista Firebase-konfiguraatiota sovellukselle $applicationId.",
            )
        }
        targetFile.parentFile.mkdirs()
        val staged = File.createTempFile("google-services-", ".tmp", targetFile.parentFile)
        try {
            staged.writeBytes(decodedConfig)
            try {
                Files.move(staged.toPath(), targetFile.toPath())
            } catch (_: FileAlreadyExistsException) {
                // A concurrent task already supplied the configuration.
            }
        } finally {
            staged.delete()
        }
    }

    private fun hasRequiredFields(
        config: String,
        applicationId: String,
    ): Boolean {
        if (config.isBlank()) return false
        val json =
            try {
                JsonSlurper().parseText(config) as? Map<*, *>
            } catch (_: JsonException) {
                null
            }
        val projectInfo = json?.get("project_info") as? Map<*, *>
        val matchingClient =
            (json?.get("client") as? List<*>)
                ?.filterIsInstance<Map<*, *>>()
                ?.firstOrNull { client ->
                    val clientInfo = client["client_info"] as? Map<*, *>
                    val androidClientInfo = clientInfo?.get("android_client_info") as? Map<*, *>
                    androidClientInfo?.get("package_name") == applicationId
                }
        val clientInfo = matchingClient?.get("client_info") as? Map<*, *>
        val apiKeys = matchingClient?.get("api_key") as? List<*>
        val hasApiKey =
            apiKeys?.any { ((it as? Map<*, *>)?.get("current_key") as? String).orEmpty().isNotBlank() } == true
        val projectNumber = projectInfo?.get("project_number")?.toString().orEmpty()
        return projectNumber.isNotEmpty() && projectNumber.all { it in '0'..'9' } &&
            !(projectInfo?.get("project_id") as? String).isNullOrBlank() &&
            !(clientInfo?.get("mobilesdk_app_id") as? String).isNullOrBlank() &&
            hasApiKey
    }

    fun writePlaceholder(
        rootGoogleServicesJsonFile: File,
        encodedConfig: String?,
        placeholderJson: String,
        targetFile: File,
    ) {
        if (rootGoogleServicesJsonFile.isFile || !encodedConfig.isNullOrBlank()) {
            if (targetFile.isFile && targetFile.readText(Charsets.UTF_8).contains(PLACEHOLDER_API_KEY)) {
                targetFile.delete()
            }
            return
        }

        if (targetFile.isFile) {
            return
        }

        targetFile.parentFile.mkdirs()
        targetFile.writeText(placeholderJson, Charsets.UTF_8)
    }

    fun verify(
        googleServicesJsonFile: File,
        applicationId: String,
    ) {
        if (!googleServicesJsonFile.isFile) {
            error(
                "Android Firebase -build vaatii tiedoston app/google-services.json. " +
                    "Pidä tiedosto gitignored-polussa paikallisesti tai luo se CI:ssä " +
                    "KNITTOOLS_GOOGLE_SERVICES_JSON_BASE64 -salaisuudesta.",
            )
        }
        val config = googleServicesJsonFile.readText(Charsets.UTF_8)
        if (config.contains(PLACEHOLDER_API_KEY)) {
            error("Release Firebase -konfiguraatio ei saa olla paikallinen debug-placeholder.")
        }
        if (!hasRequiredFields(config, applicationId)) {
            error(
                "app/google-services.json ei sisällä kelvollista Firebase-konfiguraatiota " +
                    "sovellukselle $applicationId.",
            )
        }
    }
}

val releaseSigningEnvNames =
    listOf(
        "${releaseSigningEnvPrefix}_KEYSTORE_PATH",
        "${releaseSigningEnvPrefix}_KEYSTORE_PASSWORD",
        "${releaseSigningEnvPrefix}_KEY_ALIAS",
        "${releaseSigningEnvPrefix}_KEY_PASSWORD",
    )

val releaseSigningAvailable =
    releaseSigningEnvNames.all { envName ->
        providers.environmentVariable(envName).orNull?.isNotBlank() == true
    }

fun missingEnvNames(names: List<String>): List<String> =
    names.filter { envName ->
        providers.environmentVariable(envName).orNull?.isBlank() != false
    }

fun requiredReleaseEnv(name: String): String =
    providers.environmentVariable(name).orNull?.takeIf { it.isNotBlank() }
        ?: error("Release signing requires the $name environment variable.")

fun debugBuildConfigField(
    name: String,
    vararg envNames: String,
): Provider<BuildConfigField<String>> {
    val credentialsTextProvider = debugCredentialsText
    val environmentValue =
        envNames.firstNotNullOfOrNull { envName ->
            providers.environmentVariable(envName).orNull?.takeIf { it.isNotBlank() }
        }

    return credentialsTextProvider.map { text ->
        val localValue =
            Properties()
                .also { props ->
                    StringReader(text).use { props.load(it) }
                }.getProperty(name, "")
        val value = environmentValue ?: localValue
        val quotedValue =
            "\"${value
                .replace("\\", "\\\\")
                .replace("\"", "\\\"")
                .replace("\r", "\\r")
                .replace("\n", "\\n")}\""
        BuildConfigField("String", quotedValue, null)
    }
}

android {
    namespace = "com.finnvek.knittools"
    buildToolsVersion = libs.versions.androidBuildTools.get()
    compileSdk {
        version =
            release(
                libs.versions.androidCompileSdk
                    .get()
                    .toInt(),
            ) {
                minorApiLevel =
                    libs.versions.androidCompileMinorSdk
                        .get()
                        .toInt()
            }
    }

    defaultConfig {
        applicationId = baseApplicationId
        minSdk =
            libs.versions.androidMinSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.androidTargetSdk
                .get()
                .toInt()
        versionCode = 6
        versionName = "1.0.0"
        resValue("bool", "closed_test_pro", "false")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        if (isolatedTestProfile != null) {
            // These dedicated layout and TalkBack checks run only on explicit request.
            testInstrumentationRunnerArguments["notClass"] =
                providers
                    .fileContents(rootProject.layout.projectDirectory.file("config/manual-layout-device-tests.txt"))
                    .asText
                    .get()
                    .lineSequence()
                    .filter { it.isNotBlank() && !it.startsWith("#") }
                    .joinToString(",")
        }
    }

    bundle {
        language {
            // The in-app picker can select any supported language while offline.
            enableSplit = false
        }
    }

    sourceSets {
        getByName("androidTest").assets.directories.add("$projectDir/schemas")
        getByName("androidTest").kotlin.directories.add("src/sharedTest/kotlin")
        getByName("test").kotlin.directories.add("src/sharedTest/kotlin")
        getByName("debug").kotlin.directories.add("src/debugShared/kotlin")
    }

    signingConfigs {
        create("release") {
            if (releaseSigningAvailable) {
                storeFile = file(requiredReleaseEnv("${releaseSigningEnvPrefix}_KEYSTORE_PATH"))
                storePassword = requiredReleaseEnv("${releaseSigningEnvPrefix}_KEYSTORE_PASSWORD")
                keyAlias = requiredReleaseEnv("${releaseSigningEnvPrefix}_KEY_ALIAS")
                keyPassword = requiredReleaseEnv("${releaseSigningEnvPrefix}_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            isPseudoLocalesEnabled = true
            if (isolatedTestProfile == "onboarding") {
                resValue("string", "onboarding_test_app_name", "KnitTools Preview")
            }
        }
        configureEach {
            configure<CrashlyticsExtension> {
                mappingFileUploadEnabled = name == "release"
            }
        }
        release {
            isDebuggable = false
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            if (releaseSigningAvailable) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
        resValues = true
    }

    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = true

        enable +=
            setOf(
                "NewApi",
                "InlinedApi",
                "ObsoleteSdkInt",
                "UnusedResources",
                "MissingPermission",
                "HardcodedText",
                "MissingTranslation",
                "Recycle",
                "StaticFieldLeak",
                "SetTextI18n",
                "RtlHardcoded",
                "ContentDescription",
                "PrivateResource",
                "InvalidPackage",
                "WrongThread",
            )

        disable +=
            setOf(
                "GradleDependency",
                "AndroidGradlePluginVersion",
            )

        checkGeneratedSources = false
    }
}

androidComponents {
    onVariants(selector().withBuildType("debug")) { variant ->
        val platform = sdkComponents.bootClasspath
        tasks.register<Sync>("prepareSonarLibraries") {
            group = "verification"
            description = "Collects the Android and debug compile classpath for Sonar analysis."
            from(platform)
            from(variant.compileClasspath.filter { it.extension == "jar" })
            eachFile {
                // Different classpath entries can have the same JAR name.
                path = "${UUID.nameUUIDFromBytes(file.parent.toByteArray())}/$name"
            }
            into(layout.buildDirectory.dir("sonar-libraries"))
        }
    }
    onVariants(selector().withBuildType("release")) { variant ->
        val code = playVersion
        if (alphaBundle || productionBundle) {
            variant.outputs.forEach { it.versionCode.set(checkNotNull(code)) }
        }
        val signedBundle = variant.artifacts.get(SingleArtifact.BUNDLE)
        for (track in listOf("Alpha", "Production")) {
            val destination = layout.buildDirectory.file("outputs/play/KnitTools-${track.uppercase()}-$code.aab")
            tasks.register("bundle$track") {
                group = "build"
                description = "Builds and verifies the signed Google Play bundle for $track."
                dependsOn("bundleRelease")
                doLast {
                    val source = signedBundle.get().asFile
                    PlayBundleCheck.verify(source, track, checkNotNull(code))
                    val output = destination.get().asFile
                    source.copyTo(output, overwrite = true)
                    PlayBundleCheck.verify(output, track, code)
                }
            }
            tasks.register("verify${track}Bundle") {
                group = "verification"
                description = "Checks the app, version, signature and Pro access before upload to $track."
                mustRunAfter("bundle$track")
                doLast { PlayBundleCheck.verify(destination.get().asFile, track, checkNotNull(code)) }
            }
        }
        // The stability plugin adds its tracing runtime to implementation even when tracing is off.
        variant.runtimeConfiguration.exclude(group = "com.github.skydoves", module = "compose-stability-runtime")
    }
    onVariants { variant ->
        val compileTaskName = "compile${variant.name.replaceFirstChar { it.uppercaseChar() }}Kotlin"
        // Analyzer 0.15.0 realizes unrelated AGP Preview tasks through tasks.matching.
        afterEvaluate {
            listOf("${variant.name}StabilityCheck", "${variant.name}StabilityDump").forEach { taskName ->
                tasks.named(taskName) {
                    setDependsOn(listOf(compileTaskName))
                }
            }
        }
    }
    onVariants { variant ->
        variant.buildConfigFields?.put(
            "ONBOARDING_TEST",
            BuildConfigField(
                "boolean",
                (variant.name == "debug" && isolatedTestProfile == "onboarding").toString(),
                null,
            ),
        )
        variant.buildConfigFields?.put(
            "POSTHOG_PROJECT_TOKEN",
            (
                if (optimizedSmoke &&
                    variant.name in isolatedProfileVariants
                ) {
                    providers.provider { "" }
                } else {
                    posthogProjectToken
                }
            ).map { token ->
                val safeToken = token.takeIf { it.matches(Regex("phc_[A-Za-z0-9]+")) }.orEmpty()
                BuildConfigField("String", "\"$safeToken\"", null)
            },
        )
        val enableCrashReports =
            variant.name == "release" ||
                (variant.name == "debug" && isolatedTestProfile == "activepolicy") ||
                (optimizedSmoke && variant.name in isolatedProfileVariants)
        variant.buildConfigFields?.put(
            "CRASH_REPORTING_ENABLED",
            BuildConfigField("boolean", enableCrashReports.toString(), null),
        )
        variant.buildConfigFields?.put(
            "POSTHOG_ENABLED",
            BuildConfigField("boolean", (variant.name == "release").toString(), null),
        )
    }
    onVariants { variant ->
        if (optimizedSmoke && variant.name in isolatedProfileVariants) {
            val target = android.buildTypes.getByName(variant.name)
            check(!target.isDebuggable) { "Profile targets must not be debuggable." }
            if (variant.name == "benchmarkRelease") {
                check(target.isMinifyEnabled && target.isShrinkResources) {
                    "Optimized smoke requires minification and resource shrinking."
                }
            }
            check(target.signingConfig?.name == "debug") { "Optimized smoke requires nonproduction signing." }
            variant.applicationId.set("$baseApplicationId.optimizedtest")
            variant.sources.manifests.addStaticManifestFile("$projectDir/src/optimizedSmoke/AndroidManifest.xml")
        }
    }
    onVariants(selector().withBuildType("debug")) { variant ->
        // The MockK test agent ships pre-stripped for every ABI.
        variant.deviceTests.values.forEach { test ->
            test.packaging.jniLibs.keepDebugSymbols
                .add("**/libmockkjvmtiagent.so")
        }
        val buildConfigFields =
            variant.buildConfigFields
                ?: error("Debug BuildConfig -kenttiä ei voi määrittää, koska BuildConfig ei ole käytössä.")

        buildConfigFields.put(
            "SENTRY_DSN",
            debugBuildConfigField("sentry.dsn", "KNITTOOLS_SENTRY_DSN", "SENTRY_DSN"),
        )
        buildConfigFields.put(
            "ACTIVE_POLICY_TEST",
            BuildConfigField("boolean", (isolatedTestProfile == "activepolicy").toString(), null),
        )
        isolatedTestPackageSuffix?.let { suffix ->
            variant.applicationId.set(baseApplicationId + suffix)
            variant.manifestPlaceholders.put(
                "isolatedTestAppLabel",
                if (isolatedTestProfile == "onboarding") "@string/onboarding_test_app_name" else "@string/app_name",
            )
            // Poistaa INTERNET- ja BILLING-oikeudet: testipaketti ei voi tavoittaa verkkoa eikä Play-laskutusta.
            variant.sources.manifests.addStaticManifestFile(isolatedTestManifest.asFile.path)
        }
    }
}

// google-services.json tuntee vain perustunnuksen, joten testipaketin Firebase-resurssit generoidaan sille.
// Lisäosa kytkee tunnuksen omassa konfiguroinnissaan, joten ylikirjoitus tehdään projektien arvioinnin jälkeen.
if (isolatedTestPackageSuffix != null) {
    gradle.projectsEvaluated {
        tasks.withType<GoogleServicesTask>().matching { it.name == "processDebugGoogleServices" }.configureEach {
            applicationId.set(baseApplicationId)
        }
    }
}

// Yksi lähde OWASP-tietokannan polulle: security-check antaa sen
// DEPENDENCY_CHECK_DATA_DIRECTORY-muuttujassa, muuten käytetään projektin omaa oletusta.
val dependencyCheckDataDirectory: String =
    providers
        .environmentVariable("DEPENDENCY_CHECK_DATA_DIRECTORY")
        .orElse(
            rootProject.layout.projectDirectory
                .dir(".gradle/dependency-check-data")
                .asFile.absolutePath,
        ).get()

dependencyCheck {
    formats = listOf("HTML", "JSON")
    outputDirectory = rootProject.layout.projectDirectory.dir("reports")
    data {
        directory = dependencyCheckDataDirectory
    }
    autoUpdate =
        (providers.environmentVariable("DEPENDENCY_CHECK_AUTO_UPDATE").orNull ?: "true")
            .toBoolean()
    failBuildOnCVSS =
        providers
            .environmentVariable("DEPENDENCY_CHECK_FAIL_BUILD_ON_CVSS")
            .orNull
            ?.let { value ->
                value.toFloatOrNull()?.takeIf { it.isFinite() }
                    ?: throw GradleException("DEPENDENCY_CHECK_FAIL_BUILD_ON_CVSS must be a finite number.")
            } ?: 7f
    suppressionFiles =
        listOf(
            rootProject.file("config/dependency-check-suppressions.xml").absolutePath,
        )
    scanConfigurations = listOf("debugRuntimeClasspath", "releaseRuntimeClasspath")
    // OWASP scans Gradle dependencies; OSV owns the repository's Node lockfiles.
    setScanSet(emptyList<File>())
    skipTestGroups = true
    hostedSuppressions {
        enabled = false
    }
    val dependencyCheckPnpmPath =
        providers.environmentVariable("DEPENDENCY_CHECK_PNPM_PATH").orNull
            ?: providers
                .environmentVariable("PATH")
                .orNull
                ?.split(File.pathSeparatorChar)
                ?.asSequence()
                ?.filter(String::isNotBlank)
                ?.flatMap { directory ->
                    sequenceOf("pnpm.cmd", "pnpm.exe", "pnpm")
                        .map { executable -> File(directory, executable) }
                }?.firstOrNull(File::isFile)
                ?.absolutePath
    analyzers {
        nodeAudit {
            dependencyCheckPnpmPath?.let { pnpmPath = it }
        }
        kev {
            enabled = false
        }
        ossIndex {
            enabled = false
        }
        retirejs {
            enabled = false
        }
    }
    nvd {
        providers.environmentVariable("NVD_API_KEY").orNull?.let { apiKey = it }
        delay =
            providers
                .environmentVariable("NVD_API_DELAY_MS")
                .orNull
                ?.toIntOrNull()
                ?: 6_000
        maxRetryCount =
            providers
                .environmentVariable("NVD_API_MAX_RETRY_COUNT")
                .orNull
                ?.toIntOrNull()
                ?: 20
        validForHours =
            providers
                .environmentVariable("NVD_VALID_FOR_HOURS")
                .orNull
                ?.toIntOrNull()
                ?: 24
    }
}

// Plugin 13.0.0: DataExtension asettaa hakemiston jo konstruktorissaan set()-kutsulla, joten
// ConfiguredTaskin convention(defaults.data.directory) ei pure eikä yllä oleva data.directory
// mene perille — tietokanta päätyisi polkuun $GRADLE_USER_HOME/dependency-check-data/11.0.
// Asetetaan sama polku suoraan taskeille. Korjattu upstreamissa, poistettavissa kun julkaistaan.
tasks.withType<org.owasp.dependencycheck.gradle.tasks.ConfiguredTask>().configureEach {
    data.directory.set(dependencyCheckDataDirectory)
}

// The shared checker expects reports at the root of the shared report archive.
// Always run the analysis without snapshotting unrelated reports or broken links.
tasks.matching { it.name in setOf("dependencyCheckAnalyze", "dependencyCheckAggregate") }.configureEach {
    doNotTrackState("Dependency-Check shares its output directory with unrelated report archives")
}

object PlayBundleCheck {
    // Public upload certificate fingerprint, shared with Alpha 11 and 12.
    private const val UPLOAD_SHA256 = "C31F2806EFA207CE5669647EC6902A1395788B5C0143AE3527983951F1A37D97"

    private fun digest(bytes: ByteArray): String =
        HexFormat.of().withUpperCase().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes))

    fun verify(
        file: File,
        track: String,
        version: Int,
    ) {
        check(file.isFile) { "Missing Play bundle: $file" }
        JarFile(file, true).use { jar ->
            val manifest =
                jar.getInputStream(jar.getJarEntry("base/manifest/AndroidManifest.xml")).use {
                    Resources.XmlNode.parseFrom(it).element
                }
            val attributes = manifest.attributeList
            check(attributes.single { it.name == "package" }.value == "com.finnvek.knittools") { "Wrong app" }
            val code = attributes.single { it.name == "versionCode" }.compiledItem
            check(code.prim.intDecimalValue == version) {
                "Wrong versionCode for $track. Expected $version."
            }
            val table =
                jar.getInputStream(jar.getJarEntry("base/resources.pb")).use { Resources.ResourceTable.parseFrom(it) }
            val flag =
                table.packageList
                    .single { it.packageName == "com.finnvek.knittools" }
                    .typeList
                    .single { it.name == "bool" }
                    .entryList
                    .single { it.name == "closed_test_pro" }
                    .configValueList
                    .single()
                    .value.item.prim
            check(flag.hasBooleanValue() && !flag.booleanValue) {
                "Wrong closed_test_pro for $track. Upload blocked."
            }
            for (entry in jar.entries()) {
                if (entry.isDirectory || entry.name.startsWith("META-INF/")) continue
                jar.getInputStream(entry).use { it.transferTo(OutputStream.nullOutputStream()) }
                val signer =
                    entry.codeSigners
                        ?.singleOrNull()
                        ?.signerCertPath
                        ?.certificates
                        ?.firstOrNull()
                check(signer != null && digest(signer.encoded) == UPLOAD_SHA256) { "Invalid signature: ${entry.name}" }
            }
        }
        println("Verified $track $version: $file SHA-256 ${digest(file.readBytes())}")
    }
}

gradle.taskGraph.whenReady {
    val bundleTasks = setOf(":app:bundleRelease", ":app:packageReleaseBundle", ":app:signReleaseBundle")
    if (allTasks.any { it.path in bundleTasks }) {
        check((alphaBundle && hasTask(":app:bundleAlpha")) || (productionBundle && hasTask(":app:bundleProduction"))) {
            "Select :app:bundleAlpha or :app:bundleProduction with -Pknittools.versionCode=N."
        }
    }
    // Gradle also accepts abbreviations and tasks that pull connected tests in as dependencies.
    if (isolatedTestProfile == null && allTasks.any { it.path == ":app:connectedDebugAndroidTest" }) {
        error(
            "Connected app tests require an isolated profile. " +
                "Use :app:connectedDebugAndroidTest or set -Pknittools.isolatedTest.",
        )
    }

    val appReleaseArtifactTasks =
        setOf(
            ":app:assembleRelease",
            ":app:bundleRelease",
            ":app:packageRelease",
            ":app:packageReleaseBundle",
            ":app:packageReleaseUniversalApk",
            ":app:signReleaseBundle",
            ":app:publishRelease",
        )

    val appReleaseArtifactsRequested =
        allTasks.any { task ->
            task.path in appReleaseArtifactTasks
        }
    val releaseLintRequested =
        allTasks.any { task ->
            task.path == ":app:lintRelease"
        }
    val firebaseConfigAvailable =
        googleServicesJsonConfigFile.asFile.isFile ||
            !googleServicesJsonBase64Env.orNull.isNullOrBlank()

    // Release-lint ei tuota jaeltavaa artefaktia. Ilman Firebase-konfiguraatiota
    // Google Services -resurssien generointi voidaan jättää lint-only-graafissa väliin,
    // mutta kaikki release-artefaktipolut säilyvät aidon konfiguraation takana.
    if (releaseLintRequested && !appReleaseArtifactsRequested && !firebaseConfigAvailable) {
        allTasks
            .firstOrNull { task -> task.path == ":app:processReleaseGoogleServices" }
            ?.enabled = false
    }

    if (appReleaseArtifactsRequested) {
        val missingSigningEnvNames = missingEnvNames(releaseSigningEnvNames)
        val releaseProblems =
            buildList {
                if (missingSigningEnvNames.isNotEmpty()) {
                    add(
                        "Puuttuvat release signing -muuttujat: " +
                            missingSigningEnvNames.joinToString(),
                    )
                } else {
                    val keystorePath = requiredReleaseEnv("${releaseSigningEnvPrefix}_KEYSTORE_PATH")
                    if (!file(keystorePath).isFile) {
                        add("${releaseSigningEnvPrefix}_KEYSTORE_PATH ei osoita olemassa olevaan tiedostoon.")
                    }
                }
            }

        if (releaseProblems.isNotEmpty()) {
            error(
                "Release build estetty.\n" +
                    releaseProblems.joinToString(separator = "\n") { "- $it" },
            )
        }
    }
}

val writeGoogleServicesJsonFromEnv =
    tasks.register("writeGoogleServicesJsonFromEnv") {
        group = "build setup"
        description = "Luo ignored app/google-services.json -tiedoston ympäristömuuttujasta tarvittaessa."

        val targetFile = googleServicesJsonConfigFile.asFile
        val envName = googleServicesJsonBase64EnvVar
        val encodedConfig = googleServicesJsonBase64Env.orNull
        val applicationId = baseApplicationId

        inputs.property("base64EnvName", envName)
        inputs.property("encodedConfigPresent", !encodedConfig.isNullOrBlank())
        inputs.property("applicationId", applicationId)
        outputs.file(targetFile)
        outputs.upToDateWhen { targetFile.isFile }

        doLast {
            GoogleServicesJsonTaskActions.writeFromEnv(targetFile, envName, encodedConfig, applicationId)
        }
    }

val writeGoogleServicesPlaceholderTasks =
    googleServicesPlaceholderVariants.associateWith { variantName ->
        val taskSuffix = variantName.replaceFirstChar { it.uppercaseChar() }
        tasks.register("write${taskSuffix}GoogleServicesJson") {
            group = "build setup"
            description = "Luo $variantName-buildille ignored placeholder Firebase -konfiguraation tarvittaessa."
            dependsOn(writeGoogleServicesJsonFromEnv)

            val rootFile = googleServicesJsonConfigFile.asFile
            val targetFile = googleServicesJsonFileFor(variantName).asFile
            val encodedConfig = googleServicesJsonBase64Env.orNull
            val placeholderJson = googleServicesPlaceholderJson

            inputs.files(rootFile).withPropertyName("rootGoogleServicesJsonFile")
            inputs.property("encodedConfigPresent", !encodedConfig.isNullOrBlank())
            inputs.property("placeholderJson", placeholderJson)
            outputs.file(targetFile)
            outputs.upToDateWhen {
                rootFile.isFile ||
                    !encodedConfig.isNullOrBlank() ||
                    targetFile.isFile
            }

            doLast {
                GoogleServicesJsonTaskActions.writePlaceholder(
                    rootFile,
                    encodedConfig,
                    placeholderJson,
                    targetFile,
                )
            }
        }
    }

// Only the opt-in, non-distributable benchmark and profile-collection artifacts use this file.
val optimizedSmokeGoogleServices = layout.buildDirectory.file("generated/optimizedSmoke/google-services.json")
val writeOptimizedSmokeGoogleServices =
    tasks.register("writeOptimizedSmokeGoogleServices") {
        group = "build setup"
        description = "Creates placeholder Firebase configuration for optimized smoke-test artifacts."
        val config = googleServicesPlaceholderJson.replace(baseApplicationId, "$baseApplicationId.optimizedtest")
        val output = optimizedSmokeGoogleServices
        inputs.property("placeholder", config)
        outputs.file(output)
        doLast {
            output.get().asFile.apply {
                parentFile.mkdirs()
                writeText(config)
            }
        }
    }

if (optimizedSmoke) {
    gradle.projectsEvaluated {
        tasks
            .withType<GoogleServicesTask>()
            .matching {
                it.name in
                    setOf("processBenchmarkReleaseGoogleServices", "processNonMinifiedReleaseGoogleServices")
            }.configureEach {
                googleServicesJsonFiles.set(optimizedSmokeGoogleServices.map { listOf(it.asFile) })
                dependsOn(writeOptimizedSmokeGoogleServices)
            }
    }
}

val verifyGoogleServicesJson =
    tasks.register("verifyGoogleServicesJson") {
        group = "verification"
        description = "Tarkistaa, että Android Firebase -konfiguraatio on paikallaan."
        dependsOn(writeGoogleServicesJsonFromEnv)

        val targetFile = googleServicesJsonConfigFile.asFile
        val applicationId = baseApplicationId

        inputs.files(targetFile).withPropertyName("googleServicesJsonFile")
        inputs.property("applicationId", applicationId)

        doLast {
            GoogleServicesJsonTaskActions.verify(targetFile, applicationId)
        }
    }

val firebaseConfiguredArtifactTaskNames =
    setOf(
        "assembleRelease",
        "bundleRelease",
        "packageRelease",
        "packageReleaseBundle",
        "packageReleaseUniversalApk",
        "signReleaseBundle",
        "publishRelease",
    )

val verifyPostHogConfig =
    tasks.register("verifyPostHogConfig") {
        group = "verification"
        description = "Tarkistaa, että julkaisuversion PostHog-projektitunnus on kelvollinen."

        val validToken = posthogTokenValid
        doLast {
            check(validToken.get()) {
                "Release requires KNITTOOLS_POSTHOG_PROJECT_TOKEN or ignored posthog.properties with projectToken."
            }
        }
    }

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

room {
    schemaDirectory("$projectDir/schemas")
}

baselineProfile {
    saveInSrc = true
    automaticGenerationDuringBuild = false
}

hilt {
    enableAggregatingTask = true
}

jacoco {
    toolVersion = libs.versions.jacoco.get()
}

ktlint {
    version.set(libs.versions.ktlintEngine)
    android.set(true)
    coloredOutput.set(false)
    ignoreFailures.set(false)

    filter {
        exclude("**/generated/**")
        exclude("**/build/**")
    }
}

detekt {
    buildUponDefaultConfig = true
    config.setFrom("$rootDir/config/detekt/detekt.yml")
    baseline = file("detekt-baseline.xml")
    parallel = true
}

tasks.configureEach {
    if (name.startsWith("hiltJavaCompile") && name.endsWith("UnitTest")) {
        enabled = false
    }
}

val jacocoCoverageExclusionPatterns =
    listOf(
        "**/BuildConfig.*",
        "**/R.class",
        "**/R$*.class",
        "**/*Test*.*",
        "**/*ComposableSingletons*.*",
        "**/*_Factory.*",
        "**/*_HiltModules*.*",
        "**/*Hilt*.*",
        "**/*Dagger*.*",
        "**/App.*",
        "**/App$*.*",
        "**/MainActivity.*",
        "**/MainActivity$*.*",
        "**/MainActivityKt*.*",
        "**/SentryInit.*",
        "**/SentryInit$*.*",
        "**/di/**",
        "**/ui/**",
        "**/widget/**",
        "**/auth/**",
        "**/billing/**",
        "**/pro/**",
        "**/data/datastore/**",
        "**/data/storage/**",
        "**/data/remote/**",
        "**/data/local/**",
    )

val jacocoCoverageExclusions =
    jacocoCoverageExclusionPatterns +
        jacocoCoverageExclusionPatterns.map { it.replace("/", "\\") }

tasks.register<JacocoReport>("jacocoDebugUnitTestReport") {
    group = "verification"
    description = "Luo debug-unit-testien JaCoCo XML- ja HTML-kattavuusraportit."

    dependsOn("testDebugUnitTest")

    reports {
        xml.required.set(true)
        html.required.set(true)
    }

    sourceDirectories.setFrom(files("src/main/java"))
    classDirectories.setFrom(
        files(
            fileTree(layout.buildDirectory.dir("intermediates/built_in_kotlinc/debug/compileDebugKotlin/classes")) {
                exclude(*jacocoCoverageExclusions.toTypedArray())
            },
            fileTree(layout.buildDirectory.dir("intermediates/javac/debug/compileDebugJavaWithJavac/classes")) {
                exclude(*jacocoCoverageExclusions.toTypedArray())
            },
        ),
    )

    doFirst {
        val hasClassFiles =
            classDirectories.files.any { candidate ->
                (candidate.isFile && candidate.extension == "class") ||
                    (
                        candidate.isDirectory &&
                            candidate.walkTopDown().any { file -> file.isFile && file.extension == "class" }
                    )
            }
        check(hasClassFiles) {
            "JaCoCo debug -raportille ei löytynyt yhtään luokkatiedostoa. Tarkista AGP:n luokkahakemistot."
        }
    }
    executionData.setFrom(
        fileTree(layout.buildDirectory) {
            include(
                "jacoco/testDebugUnitTest.exec",
                "outputs/unit_test_code_coverage/debugUnitTest/testDebugUnitTest.exec",
            )
        },
    )
}

dependencies {
    constraints {
        implementation(libs.kotlinx.serialization.core) {
            because("Room 2.8.x migration helpers require kotlinx.serialization 1.8.1")
        }
        implementation(libs.guava) {
            because(
                "kotlinx-coroutines-guava tuo Guava 31.0.1-jre:n; " +
                    "constraint nostaa Android-artefaktin korjattuun versioon",
            )
        }
        implementation(libs.kotlin.stdlib.jdk7) {
            because(
                "Kotlin stdlib tuo vanhan jdk7-artefaktin transitiivisesti; " +
                    "constraint nostaa sen korjattuun Kotlin-versioon",
            )
        }
        implementation(libs.work.runtime) {
            because(
                "Glance 1.1.1 tuo WorkManager 2.7.1:n, jonka inspector.jar " +
                    "sisaltaa haavoittuvan protobuf-javaliten",
            )
        }
        implementation(libs.work.runtime.ktx) {
            because("Pidetaan WorkManager runtime ja ktx samassa korjatussa versiossa")
        }
    }

    // Compose BOM
    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)
    implementation(libs.compose.ui)
    implementation(libs.compose.ui.graphics)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons.extended)
    implementation(libs.compose.animation)
    implementation(libs.compose.foundation)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(composeBom)

    // Navigation
    implementation(libs.navigation.compose)
    implementation(libs.window)

    // Lifecycle
    implementation(libs.lifecycle.process)
    implementation(libs.lifecycle.runtime)
    implementation(libs.lifecycle.runtime.compose)
    implementation(libs.lifecycle.viewmodel)

    // Room
    implementation(libs.room.runtime)
    ksp(libs.room.compiler)

    // Hilt
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.hilt.lifecycle.viewmodel.compose)

    // Coroutines
    implementation(libs.coroutines.core)
    implementation(libs.coroutines.android)
    implementation(libs.coroutines.play.services)

    // Serialization
    implementation(libs.kotlinx.serialization.json)

    // DataStore
    implementation(libs.datastore.preferences)

    // Core
    implementation(libs.core.ktx)
    implementation(libs.activity.compose)
    implementation(libs.appcompat)
    implementation(libs.webkit)

    // SplashScreen
    implementation(libs.splashscreen)

    // Google Play In-App Review
    implementation(libs.play.review)

    // Google Play In-App Updates
    implementation(libs.play.update)

    // Google Play Billing
    implementation(libs.billing)

    // Glance (home screen widgets)
    implementation(libs.glance.appwidget)
    implementation(libs.glance.material3)

    // Coil (image loading)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.ktor3)

    // Ktor (Coilin HTTP-moottori etäkuville)
    implementation(libs.ktor.client.core)
    implementation(libs.ktor.client.okhttp)

    // Firebase Crashlytics
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics)
    implementation(libs.google.transport.cct)
    implementation(libs.posthog.android)

    // Baseline Profiles
    implementation(libs.profileinstaller)
    baselineProfile(project(":baselineprofile"))

    // Sentry on vain debug-diagnostiikkaa. Release-luokkapolku tarkistetaan tools\sentry.ps1-komennolla.
    debugImplementation(libs.sentry.android.core)

    // Detekt plugins
    detektPlugins(libs.detekt.compose.rules)
    ktlintRuleset(libs.compose.rules.ktlint)
    lintChecks(libs.android.security.lints)

    // Testing
    testImplementation(libs.org.json)
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(composeBom)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.window.testing)
    androidTestImplementation(libs.ktor.client.mock)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.mockk.android)
    debugImplementation(libs.compose.ui.test.manifest)
}
