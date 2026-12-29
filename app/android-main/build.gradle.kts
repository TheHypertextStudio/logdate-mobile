@file:Suppress("UnstableApiUsage")

import app.logdate.LogDateReleaseExtension
import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.variant.ResValue
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.gradlePlayPublisher)
    alias(libs.plugins.googleServices)
    alias(libs.plugins.crashlytics)
    alias(libs.plugins.screenshot)
    alias(libs.plugins.androidx.baselineprofile)
    id("app.logdate.android-release")
    id("app.logdate.managed-devices")
    id("app.logdate.speech-bundle-verification")
    id("app.logdate.android-main-tasks")
}

managedDeviceMatrix { phone() }

val androidTestClassOverride = providers.gradleProperty("logdate.androidTestClass").orNull
val androidTestPackageOverride = providers.gradleProperty("logdate.androidTestPackage").orNull
// Runtime-only credentials for the staging sync probe. Never put tokens in source or Gradle files.
val syncProbeArguments = providers.gradleProperty("logdate.syncProbeArguments").orNull
val recoveryAcceptanceMode = providers.gradleProperty("logdate.recoveryAcceptanceMode").orNull
val recoveryAcceptanceAssetsDir = providers.gradleProperty("logdate.recoveryAcceptanceAssetsDir").orNull
val androidTestCoverageEnabled =
    providers
        .gradleProperty("logdate.androidTestCoverage")
        .map(String::toBoolean)
        .getOrElse(true)
val androidTestOrchestratorEnabled =
    providers
        .gradleProperty("logdate.androidTestOrchestrator")
        .map(String::toBoolean)
        .getOrElse(true)
val localProperties =
    Properties().apply {
        rootProject
            .file("local.properties")
            .takeIf { it.isFile }
            ?.inputStream()
            ?.use(::load)
    }
val resolvedGoogleMapsApiKey =
    System.getenv("LOGDATE_GOOGLE_MAPS_API_KEY")
        ?: providers.gradleProperty("logdate.googleMapsApiKey").orNull
        ?: localProperties.getProperty("logdate.googleMapsApiKey")
        ?: ""

/**
 * LogDate ships as studio.hypertext.logdate. The retired co.reasonabletech.logdate is still
 * installed on developer devices holding real data, and an install only upgrades in place when
 * the package matches, so -Plogdate.applicationId rebuilds the current source under the old
 * identity until those installs are migrated.
 */
val release = the<LogDateReleaseExtension>()
val baseApplicationId: String = release.applicationId

/**
 * Debug installs under their own identity so they can sit beside a dogfood build rather than
 * colliding with it. The two are signed with different keys -- dogfood with the upload key, debug
 * with the per-machine debug keystore -- so sharing one package makes them mutually exclusive:
 * neither can update the other, and the only way to swap is an uninstall that takes the user's
 * journal with it.
 *
 * Only debug moves. Dogfood must keep the production package because its whole purpose is passing
 * Digital Asset Links for passkey sign-in, which binds package and certificate together. Debug
 * cannot do passkey sign-in under any identity, so it gives up nothing here.
 */
val debugApplicationIdSuffix: String = release.debugApplicationIdSuffix

baselineProfile {
    // The recorded profile is committed in src/main/generated/baselineProfiles and ships in every release.
    // Record it with `./run perf:baseline:phone`; builds never start an emulator.
    mergeIntoMain = true
    saveInSrc = true
    automaticGenerationDuringBuild = false
}

extensions.configure<ApplicationExtension> {
    namespace = "app.logdate.client"
    compileSdk =
        libs.versions.android.compileSdk
            .get()
            .toInt()
    compileSdkMinor = 2

    dynamicFeatures +=
        setOf(
            ":client:feature:remotedisplay",
            ":client:feature:speechrecognition",
        )
    if (recoveryAcceptanceAssetsDir != null) {
        sourceSets.getByName("androidTest").assets.directories += recoveryAcceptanceAssetsDir
    }
    defaultConfig {
        applicationId = baseApplicationId
        manifestPlaceholders["watchExperienceDefault"] =
            providers
                .gradleProperty("logdate.watchExperienceDefault")
                .map(String::toBooleanStrict)
                .getOrElse(false)
                .toString()
        // Only the benchmark build type, which never ships, reads launch-intent test fixtures.
        manifestPlaceholders["acceptsTestFixtures"] = "false"
        // Quiet Save is on by default on Android phones; -Plogdate.quietSaveDefault=false withdraws it.
        manifestPlaceholders["quietSaveDefault"] =
            providers
                .gradleProperty("logdate.quietSaveDefault")
                .map(String::toBooleanStrict)
                .getOrElse(true)
                .toString()
        // Stickers stay off unless a build passes -Plogdate.stickersDefault=true, as Play testing builds do.
        manifestPlaceholders["stickersDefault"] =
            providers
                .gradleProperty("logdate.stickersDefault")
                .map(String::toBooleanStrict)
                .getOrElse(false)
                .toString()
        // Maps and Places use a dedicated Android-restricted credential. Never fall back to the
        // general Firebase API key generated from google-services.json.
        resValue("string", "google_maps_api_key", resolvedGoogleMapsApiKey)
        minSdk =
            libs.versions.android.minSdk
                .get()
                .toInt()
        targetSdk =
            libs.versions.android.targetSdk
                .get()
                .toInt()
        versionCode = release.versionCode
        versionName = release.versionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        if (androidTestClassOverride != null) {
            testInstrumentationRunnerArguments["class"] = androidTestClassOverride
        }
        if (androidTestPackageOverride != null) {
            testInstrumentationRunnerArguments["package"] = androidTestPackageOverride
        }
        if (syncProbeArguments != null) {
            testInstrumentationRunnerArguments["logdate.syncProbeArguments"] = syncProbeArguments
        }
        if (recoveryAcceptanceMode != null) {
            testInstrumentationRunnerArguments["logdate.recoveryAcceptanceMode"] = recoveryAcceptanceMode
        }
    }

    buildTypes {
        getByName("debug") {
            applicationIdSuffix = debugApplicationIdSuffix
            versionNameSuffix = "-debug"
            enableUnitTestCoverage = true
            // Local managed-device runs can disable instrumentation coverage to
            // reduce emulator memory pressure while keeping CI coverage enabled.
            enableAndroidTestCoverage = androidTestCoverageEnabled
        }
        getByName("release") {
            isMinifyEnabled = true
            isShrinkResources = true
            // Without these, R8 shrinks the shipped app using only dependency consumer rules -
            // none of AGP's baseline Android keep rules and nothing this project declares.
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            isDebuggable = false
            // Debug-signed release builds (CI's R8 check) never ship, so their
            // mapping files must not reach Crashlytics.
            configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                mappingFileUploadEnabled = !release.allowDebugReleaseSigning
            }
        }
        // The baseline profile plugin records on nonMinifiedRelease and measures on benchmarkRelease. It sets
        // shrinking and profiling on both; declaring them here lets journeys start past onboarding, as debug
        // builds already can.
        listOf("nonMinifiedRelease", "benchmarkRelease").forEach { profilingBuildType ->
            create(profilingBuildType) {
                initWith(getByName("release"))
                matchingFallbacks += listOf("release")
                manifestPlaceholders["acceptsTestFixtures"] = "true"
                configure<com.google.firebase.crashlytics.buildtools.gradle.CrashlyticsExtension> {
                    mappingFileUploadEnabled = false
                }
            }
        }
        create("dogfood") {
            initWith(getByName("debug"))
            matchingFallbacks += listOf("debug")
            // initWith copies debug's applicationIdSuffix, which would rename dogfood and break the
            // Digital Asset Links match this build type exists for -- silently, with no build
            // error. Reset both to preserve the production identity.
            applicationIdSuffix = null
            versionNameSuffix = null
            // The release plugin signs dogfood with the upload key, already trusted for
            // logdate.app's Digital Asset Links, so passkey sign-in against production works on
            // a locally built, fully debuggable install. Without the upload key on this machine
            // it falls back to the debug key, and passkey sign-in won't work until it is set up.
        }
    }

    androidResources {
        noCompress += listOf("cvr")
    }

    packaging {
        jniLibs {
            keepDebugSymbols += "**/libandroidx.graphics.path.so"
            keepDebugSymbols += "**/libdatastore_shared_counter.so"
            keepDebugSymbols += "**/libimage_processing_util_jni.so"
            keepDebugSymbols += "**/libmockkjvmtiagent.so"
            keepDebugSymbols += "**/libsqlcipher.so"
            keepDebugSymbols += "**/libsqliteJni.so"
            keepDebugSymbols += "**/libsurface_util_jni.so"
        }
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
            pickFirsts += "**/*.properties"
            pickFirsts += "META-INF/DEPENDENCIES"
            pickFirsts += "META-INF/LICENSE"
            pickFirsts += "META-INF/LICENSE.txt"
            pickFirsts += "META-INF/LICENSE.md"
            pickFirsts += "META-INF/NOTICE"
            pickFirsts += "META-INF/NOTICE.txt"
            pickFirsts += "META-INF/INDEX.LIST"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    buildFeatures {
        compose = true
        // For the generated logdate_account_type string; res values are off by default repo-wide.
        resValues = true
    }

    experimentalProperties["android.experimental.enableScreenshotTest"] = true

    testOptions {
        animationsDisabled = true
        // Local managed-device runs can disable orchestration when UTP fails during
        // per-test process result collection. CI keeps orchestration on by default.
        if (androidTestOrchestratorEnabled) {
            execution = "ANDROID_TEST_ORCHESTRATOR"
        }
        unitTests.all {
            it.maxHeapSize = "4g"
            // Robolectric's Android 16 runtime uses Java's file-descriptor bridge.
            it.jvmArgs("--add-exports=java.base/jdk.internal.access=ALL-UNNAMED")
        }
    }
}

androidComponents {
    onVariants { variant ->
        // Account authentication must use the final package, including variant suffixes and overrides.
        variant.resValues.put(
            variant.makeResValueKey("string", "logdate_account_type"),
            variant.applicationId.map { ResValue("$it.account") },
        )
    }
}

kotlin {
    compilerOptions {
        freeCompilerArgs.add("-opt-in=kotlin.uuid.ExperimentalUuidApi")
    }
}

play {
    track.set(release.playTrack)
    defaultToAppBundles.set(true)
    // Keyless: CI signs in with Workload Identity Federation as the Play service
    // account. A service-account JSON in ANDROID_PUBLISHER_CREDENTIALS still wins.
    useApplicationDefaultCredentials.set(System.getenv("ANDROID_PUBLISHER_CREDENTIALS").isNullOrBlank())
    // Uploads get Play's highest versionCode + 1, so codes never collide or go
    // backwards whatever happens to git history. AUTO queries Play during every
    // release build, so it is limited to publishing; plain builds keep their
    // local versionCode and need no Play credentials.
    resolutionStrategy.set(
        if (release.playPublishRequested) {
            com.github.triplet.gradle.androidpublisher.ResolutionStrategy.AUTO
        } else {
            com.github.triplet.gradle.androidpublisher.ResolutionStrategy.FAIL
        },
    )
}

dependencies {
    constraints {
        // androidx.navigationevent 1.1.x throws if OnBackInvoked dispatches progress after input detachment.
        implementation(libs.androidx.navigationevent)
        implementation(libs.androidx.navigationevent.compose)
    }
    implementation(projects.app.composeMain)
    implementation(projects.client.location)
    implementation(libs.androidx.profileinstaller)
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.crashlytics)
    implementation(libs.firebase.analytics)
    baselineProfile(project(":benchmark:phone-macro"))
    implementation(libs.androidx.work.runtime)

    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
    debugImplementation(projects.client.media)

    testImplementation(libs.kotlin.test)
    testImplementation(libs.robolectric)
    testImplementation(projects.client.ui)
    testImplementation(libs.androidx.datastore.preferences)
    testImplementation(libs.kotlin.test.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.kotlinx.datetime)
    testImplementation(libs.kotlinx.serialization.json)
    testImplementation(libs.mockk)
    testImplementation(project.dependencies.platform(libs.koin.bom))
    testImplementation(libs.koin.core)
    testImplementation(libs.compose.runtime)
    testImplementation(libs.compose.foundation)
    testImplementation(libs.nav3.runtime)
    testImplementation(libs.androidx.health.connect)
    testImplementation(libs.play.services.wearable)
    testImplementation(libs.wear.remote.interactions)
    testImplementation(projects.client.feature.core)
    testImplementation(projects.client.data)
    testImplementation(projects.client.database)
    testImplementation(projects.client.domain)
    testImplementation(projects.client.healthConnect)
    testImplementation(projects.client.media)
    testImplementation(projects.client.notifications)
    testImplementation(projects.client.feature.editor)
    testImplementation(projects.client.repository)
    testImplementation(projects.client.sync)
    testImplementation(projects.client.device)
    testImplementation(projects.client.datastore)
    testImplementation(libs.ktor.client.core)
    testImplementation(libs.ktor.client.mock)
    testImplementation(libs.ktor.client.content.negotiation)
    testImplementation(libs.ktor.serialization.kotlinx.json)
    testImplementation(projects.client.networking)
    testImplementation(projects.shared.config)
    testImplementation(projects.shared.model)

    androidTestImplementation(projects.app.composeMain)
    androidTestImplementation(projects.client.feature.core)
    androidTestImplementation(projects.client.feature.editor)
    androidTestImplementation(projects.client.feature.events)
    androidTestImplementation(projects.client.feature.journal)
    androidTestImplementation(projects.client.feature.library)
    androidTestImplementation(libs.kotlinx.serialization.json)
    androidTestImplementation(projects.client.feature.postcards)
    androidTestImplementation(projects.client.feature.timeline)
    androidTestImplementation(projects.client.feature.locationTimeline)
    androidTestImplementation(projects.client.feature.onboarding)
    androidTestImplementation(projects.client.awareness)
    androidTestImplementation(projects.client.domain)
    androidTestImplementation(projects.client.healthConnect)
    androidTestImplementation(projects.client.intelligence)
    androidTestImplementation(projects.client.location)
    androidTestImplementation(projects.client.media)
    androidTestImplementation(projects.client.networking)
    androidTestImplementation(projects.client.notifications)
    androidTestImplementation(projects.client.permissions)
    androidTestImplementation(projects.client.repository)
    androidTestImplementation(projects.client.database)
    androidTestImplementation(projects.client.data)
    androidTestImplementation(projects.client.datastore)
    androidTestImplementation(projects.client.sharing)
    androidTestImplementation(projects.client.sync)
    androidTestImplementation(projects.client.device)
    androidTestImplementation(projects.client.util)
    androidTestImplementation(projects.client.feature.rewind)
    androidTestImplementation(projects.client.feature.print)
    androidTestImplementation(projects.client.feature.stickers)
    androidTestImplementation(projects.shared.config)
    androidTestImplementation(projects.shared.model)
    androidTestImplementation(libs.nav3.runtime)
    androidTestImplementation(libs.kotlin.test.junit)
    androidTestImplementation(libs.play.services.wearable)
    androidTestImplementation(libs.play.services.location)
    androidTestImplementation(libs.androidx.datastore.preferences)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.kotlinx.datetime)
    androidTestImplementation(libs.ktor.client.core)
    androidTestImplementation(libs.ktor.client.okhttp)
    androidTestImplementation(libs.room.runtime)
    androidTestImplementation(libs.sqlcipher.android)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.rules)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.mockk.android)
    androidTestImplementation(libs.coil.compose)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestUtil(libs.androidx.test.orchestrator)
    // Emulator-only WebAuthn provider, installed alongside the app so instrumented tests can
    // drive a real Credential Manager ceremony. A project() dependency cannot be used here:
    // androidTestUtil requires every resolved file to be an APK, and a project dependency
    // brings the module's runtime classpath with it.
    if (!providers.gradleProperty("logdate.skipPasskeyTestProvider").map(String::toBoolean).getOrElse(false)) {
        androidTestUtil(
            files(
                rootProject.layout.projectDirectory
                    .file("tools/passkey-test-provider/build/outputs/apk/debug/passkey-test-provider-debug.apk"),
            ),
        )
    }
    androidTestImplementation(libs.androidx.window.testing)
    androidTestImplementation(libs.androidx.ui.test.junit4)
    androidTestImplementation(libs.androidx.activity.compose)
    androidTestImplementation(libs.compose.material3)
    androidTestImplementation(libs.napier)
    androidTestImplementation(libs.okio)
    androidTestImplementation(libs.media3.common)
    androidTestImplementation(libs.media3.session)
    androidTestImplementation(project.dependencies.platform(libs.koin.bom))
    androidTestImplementation(libs.koin.core)
    androidTestImplementation(libs.koin.android)
    androidTestImplementation(libs.koin.androidx.workmanager)
    androidTestImplementation(libs.androidx.work.runtime)
    androidTestImplementation(libs.androidx.work.testing)
    androidTestImplementation(libs.androidx.glance.appwidget)
    androidTestImplementation(projects.client.feature.androidWidgets)
    androidTestImplementation(libs.koin.test)
    androidTestImplementation(projects.client.feature.library)
    androidTestImplementation(projects.client.feature.search)
    androidTestImplementation(projects.client.theme)
    androidTestImplementation(projects.client.ui)
    androidTestImplementation(libs.androidx.camera.view)
    androidTestImplementation(libs.compose.material.icons.extended)

    screenshotTestImplementation(libs.androidx.ui.tooling)
    screenshotTestImplementation(libs.screenshot.validation.api)
    screenshotTestImplementation(libs.compose.material3)
    screenshotTestImplementation(libs.compose.material.icons.extended)
    screenshotTestImplementation(libs.compose.components.resources)
    screenshotTestImplementation(libs.compose.runtime)
    screenshotTestImplementation(libs.compose.foundation)
    screenshotTestImplementation(projects.client.awareness)
    screenshotTestImplementation(projects.client.feature.editor)
    screenshotTestImplementation(projects.client.screenshotScenes)
    screenshotTestImplementation(projects.client.feature.core)
    screenshotTestImplementation(projects.client.feature.events)
    screenshotTestImplementation(projects.client.feature.postcards)
    screenshotTestImplementation(projects.client.calendarSync)
    screenshotTestImplementation(projects.client.feature.onboarding)
    screenshotTestImplementation(projects.client.feature.journal)
    screenshotTestImplementation(projects.client.feature.rewind)
    screenshotTestImplementation(projects.client.feature.timeline)
    screenshotTestImplementation(projects.client.feature.locationTimeline)
    screenshotTestImplementation(projects.client.feature.library)
    screenshotTestImplementation(projects.client.feature.search)
    screenshotTestImplementation(projects.client.permissions)
    screenshotTestImplementation(projects.client.domain)
    screenshotTestImplementation(projects.client.data)
    screenshotTestImplementation(projects.client.database)
    screenshotTestImplementation(projects.client.media)
    screenshotTestImplementation(projects.client.sync)
    screenshotTestImplementation(projects.client.location)
    screenshotTestImplementation(projects.client.repository)
    screenshotTestImplementation(projects.client.ui)
    screenshotTestImplementation(projects.client.util)
    screenshotTestImplementation(projects.client.billing)
    screenshotTestImplementation(projects.client.theme)
    screenshotTestImplementation(projects.shared.model)
    screenshotTestImplementation(projects.app.composeMain)
    screenshotTestImplementation(libs.coil.compose)
    screenshotTestImplementation(libs.kotlinx.datetime)
    screenshotTestImplementation(libs.nav3.ui)
    androidTestImplementation(libs.nav3.ui)
    screenshotTestImplementation(libs.nav3.runtime)
}
