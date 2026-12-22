@file:Suppress("UnstableApiUsage")

import dev.detekt.gradle.Detekt
import dev.detekt.gradle.DetektCreateBaselineTask
import dev.detekt.gradle.extensions.DetektExtension
import org.jetbrains.kotlin.gradle.dsl.ExplicitApiMode
import org.jetbrains.kotlin.gradle.dsl.KotlinProjectExtension
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnPlugin
import org.jetbrains.kotlin.gradle.targets.wasm.yarn.WasmYarnRootExtension
import org.jlleitschuh.gradle.ktlint.KtlintExtension
import org.jlleitschuh.gradle.ktlint.tasks.BaseKtLintCheckTask

plugins {
    id("app.logdate.home-workspace")
    id("app.logdate.compose-visibility")
    id("app.logdate.screenshot-coverage")
    id("app.logdate.coverage-reports")
    id("app.logdate.dead-code-gate")
    // this is necessary to avoid the plugins to be loaded multiple times
    // in each subproject's classloader
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.multiplatform) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.android.kmp.library) apply false
    alias(libs.plugins.androidx.benchmark) apply false
    alias(libs.plugins.androidx.baselineprofile) apply false
    alias(libs.plugins.composeMultiplatform) apply false
    alias(libs.plugins.compose.compiler) apply false
    alias(libs.plugins.kotlinx.serialization) apply false
    alias(libs.plugins.gradlePlayPublisher) apply false
    alias(libs.plugins.dokka)
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.benManesVersions)
    // Loaded here, beside the Android and Kotlin Gradle plugins it inspects; the dead-code gate
    // applies it to every module.
    alias(libs.plugins.dependencyAnalysis)
}

// Pins the npm `ws` package pulled in transitively by the wasmJs() browser() targets
// (shared/model, shared/config, client/util, client/networking) to a version without the
// known memory-exhaustion/uninitialized-memory-disclosure advisories. Kotlin/Wasm's default
// resolution otherwise settles on whatever `karma`/`webpack-dev-server` last pinned.
plugins.withType<WasmYarnPlugin> {
    the<WasmYarnRootExtension>().resolution("ws", "8.21.0")
}

// Robolectric downloads its Android runtime jars while tests run, from Maven Central unless told
// otherwise. The same mirror the build resolves from (repositories.settings.gradle.kts) avoids
// Maven Central's rate limit on CI runners.
subprojects {
    tasks.withType<Test>().configureEach {
        systemProperty("robolectric.dependency.repo.url", "https://maven-central.storage-download.googleapis.com/maven2/")
    }
}

// build-logic is an included build, so a root `./gradlew test` never reaches its tests. They cover
// release signing resolution, which decides what the Play publish uploads with, so the root `test`
// task runs them too.
tasks.register("verifyKtlintCoversKotlinSources") {
    group = "verification"
    description = "Fails if a module has Kotlin sources that none of its ktlint tasks reads."
    notCompatibleWithConfigurationCache("Inspects the ktlint tasks of every project.")
    doLast {
        val uncovered =
            subprojects.filter { module ->
                val hasKotlinSources = module.fileTree("src") { include("**/*.kt") }.files.isNotEmpty()
                if (!hasKotlinSources) return@filter false
                val ktlintTasks = module.tasks.withType<BaseKtLintCheckTask>()
                val sourceSetTasks =
                    ktlintTasks.any {
                        it.name.startsWith("runKtlintCheckOver") && !it.name.endsWith("OverKotlinScripts")
                    }
                val scriptTaskReadsKotlin =
                    ktlintTasks.any { task ->
                        task.name.endsWith("OverKotlinScripts") && task.source.files.any { it.extension == "kt" }
                    }
                !sourceSetTasks && !scriptTaskReadsKotlin
            }
        if (uncovered.isNotEmpty()) {
            throw GradleException(
                "ktlintCheck does not lint the Kotlin sources of: " + uncovered.joinToString { it.path },
            )
        }
    }
}

tasks.register("test") {
    group = "verification"
    description = "Runs the build-logic tests, which the subprojects' test tasks do not reach."
    dependsOn(gradle.includedBuild("build-logic").task(":test"))
}

val ktlintEngineVersion = libs.versions.ktlintEngine.get()

subprojects {
    apply {
        plugin("org.jlleitschuh.gradle.ktlint")
    }

    if (hasMainSources()) {
        apply(plugin = "org.jetbrains.dokka")
    }

    configure<KtlintExtension> {
        version.set(ktlintEngineVersion)
        filter {
            exclude { it.file.path.contains("/build/") }
        }
    }

    // Modules on AGP's built-in Kotlin never apply a Kotlin plugin, so the ktlint plugin finds no Kotlin
    // source sets and registers only the Kotlin-script tasks. Point those tasks at the module's
    // Kotlin sources too, so `ktlintCheck` and `ktlintFormat` cover them.
    afterEvaluate {
        val coversKotlinSources =
            tasks.names.any {
                it.startsWith("runKtlintCheckOver") && it != "runKtlintCheckOverKotlinScripts"
            }
        if (coversKotlinSources) return@afterEvaluate
        tasks.withType<BaseKtLintCheckTask>().configureEach {
            if (name.endsWith("OverKotlinScripts")) {
                source(fileTree("src") { include("**/*.kt") })
            }
        }
    }

    // Size limits and the dead-code gate's unused-declaration rules (see config/detekt/detekt.yml).
    // Only the plain `detekt` task runs; type-resolution tasks are disabled in gradle.properties.
    apply { plugin("dev.detekt") }
    configure<DetektExtension> {
        buildUponDefaultConfig.set(true)
        config.setFrom(rootProject.file("config/detekt/detekt.yml"))
        // Main source sets only: every `src/<name>Test*/` and `src/test/` tree is skipped.
        source.setFrom(
            fileTree("src") {
                include("**/*.kt")
                exclude("test/**", "*Test*/**")
            },
        )
        // Only modules with pre-existing findings carry a baseline; a missing file is not an error.
        baseline.set(file("detekt-baseline.xml").takeIf { it.exists() })
        parallel.set(false)
    }
    tasks.withType<DetektCreateBaselineTask>().configureEach {
        baseline.set(file("detekt-baseline.xml"))
    }
    // The plain task doesn't read the Kotlin extension, so pass the module's explicit API mode on:
    // without it RedundantVisibilityModifier flags the `public` modifiers explicit API requires.
    val detektExplicitApiArgs =
        provider {
            when (extensions.findByType<KotlinProjectExtension>()?.explicitApi) {
                ExplicitApiMode.Strict -> listOf("-Xexplicit-api=strict")
                ExplicitApiMode.Warning -> listOf("-Xexplicit-api=warning")
                else -> emptyList()
            }
        }
    tasks.withType<Detekt>().configureEach { freeCompilerArgs.addAll(detektExplicitApiArgs) }
    tasks.withType<DetektCreateBaselineTask>().configureEach { freeCompilerArgs.addAll(detektExplicitApiArgs) }

    // The Compose preview renderer reads library R classes from the screenshot test compile
    // classpath beside the app's runtime R.jar. When the two classpaths resolve a library to
    // different versions, it pairs one version's R with the other's R$attr and every preview fails
    // with "disagree on InnerClasses attribute" (androidx.customview 1.0.0 against 1.2.0). Resolve
    // each screenshot test compile classpath to the versions its runtime classpath uses.
    pluginManager.withPlugin("com.android.compose.screenshot") {
        configurations.configureEach {
            val compileName =
                when {
                    name.endsWith("ScreenshotTestCompileClasspath") -> {
                        name
                    }

                    name.endsWith("ScreenshotTestRuntimeClasspath") -> {
                        name.removeSuffix("RuntimeClasspath") + "CompileClasspath"
                    }

                    else -> {
                        return@configureEach
                    }
                }
            val runtimeName = compileName.removeSuffix("CompileClasspath") + "RuntimeClasspath"
            val compile = configurations.findByName(compileName) ?: return@configureEach
            val runtime = configurations.findByName(runtimeName) ?: return@configureEach
            compile.shouldResolveConsistentlyWith(runtime)
        }
    }

    dependencies {
        components {
            listOf(
                "io.coil-kt.coil3:coil-core-jvm",
                "io.coil-kt.coil3:coil-core-iossimulatorarm64",
            ).forEach { moduleId ->
                withModule(moduleId) {
                    allVariants {
                        withDependencies {
                            removeAll { it.group == "org.jetbrains.skiko" }
                        }
                    }
                }
            }
        }
    }
}

// buildHealth fails on every dependency issue it finds, so it gates rather than reports. See the
// Lint section of docs/DEVELOPMENT.md.
dependencyAnalysis {
    issues {
        all {
            onAny {
                severity("fail")
            }
        }
    }
}

val atprotoModulePaths =
    listOf(
        ":shared:atproto-crypto",
        ":shared:atproto-syntax",
        ":shared:atproto-identity",
        ":shared:atproto-xrpc",
        ":shared:atproto-repo",
        ":shared:atproto-plc",
        ":shared:atproto-lexicon",
        ":shared:atproto-pds",
        ":shared:atproto-pds-runtime",
        ":shared:atproto-oauth-client",
    )

val androidScreenshotValidationTasks =
    listOf(
        ":app:android-main:validateDebugScreenshotTest",
        ":app:wear:validateDebugScreenshotTest",
    )

val androidScreenshotUpdateTasks =
    listOf(
        ":app:android-main:updateDebugScreenshotTest",
        ":app:wear:updateDebugScreenshotTest",
    )

val universalScreenshotHostModules =
    listOf(
        ":app:compose-main",
        ":client:awareness",
        ":client:feature:core",
        ":client:feature:editor",
        ":client:feature:events",
        ":client:feature:journal",
        ":client:feature:library",
        ":client:feature:location-timeline",
        ":client:feature:onboarding",
        ":client:feature:postcards",
        ":client:feature:print",
        ":client:feature:rewind",
        ":client:feature:search",
        ":client:feature:timeline",
        ":client:media",
        ":client:permissions",
        ":client:screenshot-scenes",
        ":client:sharing",
        ":client:theme",
        ":client:ui",
    )

fun existingTaskPaths(
    projectPaths: List<String>,
    taskName: String,
): List<String> =
    projectPaths.mapNotNull { path ->
        findProject(path)?.tasks?.findByName(taskName)?.path
    }

/**
 * Empty parent projects and test-only suites have no main source set to document.
 *
 * `:app:compose-main` is left out for now: its lifecycle ViewModel Compose APIs resolve to
 * JetBrains' artifact on desktop and iOS but Google's on Android, so the common metadata
 * compilation Dokka needs can't see them, although every platform compiles.
 */
fun Project.hasMainSources(): Boolean =
    path != ":app:compose-main" &&
        file("src").listFiles().orEmpty().any { it.isDirectory && (it.name == "main" || it.name.endsWith("Main")) }

// The API reference merges every module with main sources into one site at build/dokka/html.
dependencies {
    subprojects.filter { it.hasMainSources() }.forEach { dokka(project(it.path)) }
}

tasks.register("generateAtprotoDokka") {
    group = "documentation"
    description = "Generate Dokka HTML publications for every ATProto module, and the merged site."
    dependsOn(atprotoModulePaths.map { "$it:dokkaGeneratePublicationHtml" })
    dependsOn(":dokkaGeneratePublicationHtml")
}

tasks.register("publishAtprotoToMavenLocal") {
    group = "publishing"
    description = "Publish every ATProto module and the lexicon Gradle plugin to the local Maven repository."
    dependsOn(atprotoModulePaths.map { "$it:publishToMavenLocal" })
    dependsOn(gradle.includedBuild("atproto-lexicon-gradle-plugin").task(":publishToMavenLocal"))
}

tasks.register("managedPhoneDebugAndroidTest") {
    group = "verification"
    description = "Run app/android-main instrumented tests on the oldest-supported and flagship managed phones."
    dependsOn(":app:android-main:phoneDevicesGroupDebugAndroidTest")
}

tasks.register("managedAndroidSmoke") {
    group = "verification"
    description = "Run the fast managed Android smoke lane for app/android-main on the flagship phone and tablet."
    dependsOn(":app:android-main:smokeDevicesGroupDebugAndroidTest")
}

tasks.register("managedAndroidMatrix") {
    group = "verification"
    description = "Run the managed Android phone and tablet matrix for app/android-main."
    dependsOn(":app:android-main:deviceMatrixGroupDebugAndroidTest")
}

tasks.register("managedTabletDebugAndroidTest") {
    group = "verification"
    description = "Run app/android-main instrumented tests on the managed tablet device."
    dependsOn(":app:android-main:tabletDevicesGroupDebugAndroidTest")
}

tasks.register("managedWearDebugAndroidTest") {
    group = "verification"
    description = "Run app/wear instrumented tests on the shared managed Wear OS device."
    dependsOn(":app:wear:wearDevicesGroupDebugAndroidTest")
}

tasks.register("managedPhoneBenchmark") {
    group = "verification"
    description = "Run phone macrobenchmarks on the shared managed benchmark device."
    dependsOn(":benchmark:phone-macro:phoneBenchmarkDevicesGroupBenchmarkReleaseAndroidTest")
}

tasks.register("managedWearBenchmark") {
    group = "verification"
    description = "Run Wear OS macrobenchmarks on the shared managed benchmark device."
    dependsOn(":benchmark:wear-macro:wearBenchmarkDevicesGroupBenchmarkReleaseAndroidTest")
}

tasks.register("managedMicroBenchmark") {
    group = "verification"
    description = "Run Android microbenchmarks on the managed phone device."
    dependsOn(":benchmark:micro:microBenchmarkDevicesGroupReleaseAndroidTest")
}

tasks.register("managedBenchmark") {
    group = "verification"
    description = "Run all managed phone and Wear benchmark suites."
    dependsOn(
        "managedPhoneBenchmark",
        "managedWearBenchmark",
    )
}

tasks.register("validateAndroidScreenshots") {
    group = "verification"
    description = "Validate Android and Wear screenshot baselines using the Android screenshot plugin."
    dependsOn(androidScreenshotValidationTasks)
}

tasks.register("updateAndroidScreenshots") {
    group = "verification"
    description = "Update Android and Wear screenshot baselines using the Android screenshot plugin."
    dependsOn(androidScreenshotUpdateTasks)
}

val validateDesktopScreenshots =
    tasks.register("validateDesktopScreenshots") {
        group = "verification"
        description = "Validate committed Desktop screenshot baselines."
        dependsOn(":app:compose-main:validateDesktopScreenshotTest")
    }

val validateIosScreenshots =
    tasks.register("validateIosScreenshots") {
        group = "verification"
        description =
            "Run the iOS simulator host-test lane for screenshot-covered UI modules. " +
            "This is the iOS half of the universal screenshot contract until an iOS baseline renderer lands."
    }

tasks.register("updateDesktopScreenshots") {
    group = "verification"
    description = "Update committed Desktop screenshot baselines."
    dependsOn(":app:compose-main:updateDesktopScreenshotTest")
}

tasks.register("updateIosScreenshots") {
    group = "verification"
    description =
        "Placeholder for future iOS screenshot baseline updates. " +
        "iOS currently validates through simulator host tests only."
    doLast {
        logger.lifecycle(
            "iOS baseline updates are not implemented yet. " +
                "Use validateIosScreenshots to run the iOS visual lane.",
        )
    }
}

tasks.register("validateAllScreenshots") {
    group = "verification"
    description =
        "Run the universal screenshot lane across Android, Wear, Desktop, and iOS. " +
        "Android/Wear/Desktop use baseline screenshots; iOS uses a simulator validation lane."
    dependsOn(
        "validateAndroidScreenshots",
        "validateDesktopScreenshots",
        "validateIosScreenshots",
    )
}

tasks.register("updateAllScreenshots") {
    group = "verification"
    description =
        "Update every supported screenshot baseline lane. " +
        "Today this updates Android/Wear/Desktop baselines and leaves iOS as validate-only."
    dependsOn(
        "updateAndroidScreenshots",
        "updateDesktopScreenshots",
    )
}

gradle.projectsEvaluated {
    validateIosScreenshots.configure {
        dependsOn(existingTaskPaths(universalScreenshotHostModules, "iosSimulatorArm64Test"))
    }
}

tasks.register("managedAndroidPerformance") {
    group = "verification"
    description = "Run the managed Android phone performance lane: phone macrobenchmarks, microbenchmarks, and baseline profile generation."
    dependsOn(
        "managedPhoneBenchmark",
        "managedMicroBenchmark",
        "generatePhoneBaselineProfile",
    )
}

tasks.register("generatePhoneBaselineProfile") {
    group = "verification"
    description = "Record the phone app baseline and startup profiles and save them in its sources."
    dependsOn(":app:android-main:generateBaselineProfile")
}

tasks.register("generateWearBaselineProfile") {
    group = "verification"
    description = "Record the Wear app baseline profile and save it in its sources."
    dependsOn(":app:wear:generateBaselineProfile")
}

tasks.register("managedDeviceDebugAndroidTest") {
    group = "verification"
    description = "Run all instrumented tests on the shared managed phone, tablet, and Wear OS device matrix."
    dependsOn(
        ":app:android-main:deviceMatrixGroupDebugAndroidTest",
        "managedWearDebugAndroidTest",
    )
}
