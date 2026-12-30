plugins {
    `kotlin-dsl`
}

repositories {
    google()
    // See repositories.settings.gradle.kts: the mirror avoids Maven Central's rate limit on CI.
    maven("https://maven-central.storage-download.googleapis.com/maven2/") {
        name = "MavenCentralMirror"
    }
    // The Plugin Portal comes before Maven Central: plugin markers live only on the portal, and a
    // 429 from Maven Central fails resolution instead of falling through to the next repository.
    gradlePluginPortal()
    mavenCentral()
}

dependencies {
    compileOnly(kotlin("compiler-embeddable"))
    testImplementation(kotlin("compiler-embeddable"))
    testImplementation(kotlin("test"))
    implementation(libs.commons.compress)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.dokka.gradlePlugin)
    implementation(libs.binaryCompatibilityValidator.gradlePlugin)
    // The root build puts these on every module's classpath, at the versions the catalog names.
    compileOnly(libs.android.gradlePlugin)
    compileOnly(libs.kotlin.gradlePlugin)
    compileOnly(libs.kover.gradlePlugin)
}

// TestKit builds that apply build-logic's convention plugins need the plugins those conventions
// configure, which the real build puts on the classpath from its root project.
val testPluginClasspath = configurations.create("testPluginClasspath")
dependencies {
    testPluginClasspath(libs.android.gradlePlugin)
    testPluginClasspath(libs.kotlin.gradlePlugin)
    testPluginClasspath(libs.kotlin.serialization.gradlePlugin)
}
tasks.pluginUnderTestMetadata {
    pluginClasspath.from(testPluginClasspath)
}

tasks.test {
    useJUnitPlatform()
    // Keeps TestKit's Gradle home, with its instrumented plugin jars, in this build's output.
    systemProperty(
        "logdate.testKitDir",
        layout.buildDirectory
            .dir("test-kit")
            .get()
            .asFile.absolutePath,
    )
}

gradlePlugin {
    plugins {
        register("settingsUi") {
            id = "app.logdate.settings-ui"
            implementationClass = "app.logdate.SettingsUiPlugin"
        }
        register("composeVisibility") {
            id = "app.logdate.compose-visibility"
            implementationClass = "app.logdate.ComposeVisibilityPlugin"
        }
        register("homeWorkspace") {
            id = "app.logdate.home-workspace"
            implementationClass = "app.logdate.HomeWorkspacePlugin"
        }
        register("screenshotCoverage") {
            id = "app.logdate.screenshot-coverage"
            implementationClass = "app.logdate.ScreenshotCoveragePlugin"
        }
        register("atprotoPublishedModule") {
            id = "app.logdate.atproto-published-module"
            implementationClass = "app.logdate.AtprotoPublishedModulePlugin"
        }
        register("speechModel") {
            id = "app.logdate.speech-model"
            implementationClass = "app.logdate.SpeechModelPlugin"
        }
        register("speechModelCatalog") {
            id = "app.logdate.speech-model-catalog"
            implementationClass = "app.logdate.SpeechModelCatalogPlugin"
        }
        register("speechBundleVerification") {
            id = "app.logdate.speech-bundle-verification"
            implementationClass = "app.logdate.SpeechBundleVerificationPlugin"
        }
        register("androidMainTasks") {
            id = "app.logdate.android-main-tasks"
            implementationClass = "app.logdate.AndroidMainTasksPlugin"
        }
        register("dynamicFeature") {
            id = "app.logdate.dynamic-feature"
            implementationClass = "app.logdate.DynamicFeaturePlugin"
        }
        register("testDatabaseEnvironment") {
            id = "app.logdate.test-database-environment"
            implementationClass = "app.logdate.TestDatabaseEnvironmentPlugin"
        }
        register("kmpBase") {
            id = "app.logdate.kmp-base"
            implementationClass = "app.logdate.KmpBasePlugin"
        }
        register("kmpLibrary") {
            id = "app.logdate.kmp-library"
            implementationClass = "app.logdate.KmpLibraryPlugin"
        }
        register("composeFeature") {
            id = "app.logdate.compose-feature"
            implementationClass = "app.logdate.ComposeFeaturePlugin"
        }
        register("jvmService") {
            id = "app.logdate.jvm-service"
            implementationClass = "app.logdate.JvmServiceConventionPlugin"
        }
        register("benchmark") {
            id = "app.logdate.benchmark"
            implementationClass = "app.logdate.BenchmarkConventionPlugin"
        }
        register("managedDevices") {
            id = "app.logdate.managed-devices"
            implementationClass = "app.logdate.ManagedDevicesPlugin"
        }
        register("coverageReports") {
            id = "app.logdate.coverage-reports"
            implementationClass = "app.logdate.CoverageReportsPlugin"
        }
        register("androidRelease") {
            id = "app.logdate.android-release"
            implementationClass = "app.logdate.LogDateReleasePlugin"
        }
        register("deadCodeGate") {
            id = "app.logdate.dead-code-gate"
            implementationClass = "app.logdate.DeadCodeGatePlugin"
        }
    }
}
