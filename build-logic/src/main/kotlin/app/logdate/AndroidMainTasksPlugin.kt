package app.logdate

import org.gradle.api.GradleException
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Exec
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.register
import org.gradle.kotlin.dsl.withType

/**
 * Shared task wiring for the main Android application: preview/test heap sizing,
 * desugaring dependencies, uninstall protection, placeholder Firebase config
 * generation, and the emulator-only passkey test provider APK dependency.
 */
class AndroidMainTasksPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        configureTestTasks(project)
        configureAndroidTestDependencies(project)
        configureUninstallGuard(project)
        project.pluginManager.withPlugin("app.logdate.android-release") {
            configureLocalGoogleServices(project)
        }
    }

    private fun configureTestTasks(project: Project) {
        val screenshotTestMaxHeap = project.providers.gradleProperty("logdate.screenshotTest.maxHeap").orElse("12g")
        val screenshotTestForkEvery = project.providers.gradleProperty("logdate.screenshotTest.forkEvery").map(String::toLong)
        val screenshotTestInclude = project.providers.gradleProperty("logdate.screenshotTest.include")
        val screenshotTestExclude = project.providers.gradleProperty("logdate.screenshotTest.exclude")

        project.tasks.withType<Test>().configureEach {
            if (name.contains("Screenshot", ignoreCase = true)) {
                maxHeapSize = screenshotTestMaxHeap.get()
                screenshotTestForkEvery.orNull?.let { forkEvery = it }
                filter {
                    patterns(screenshotTestInclude).forEach { includeTestsMatching(it) }
                    patterns(screenshotTestExclude).forEach { excludeTestsMatching(it) }
                }
            } else {
                maxHeapSize = "4g"
            }
        }
    }

    private fun configureAndroidTestDependencies(project: Project) {
        project.tasks.configureEach {
            if (name.startsWith("mergeExtDex") && name.endsWith("AndroidTest")) {
                val variantName =
                    name
                        .removePrefix("mergeExtDex")
                        .removeSuffix("AndroidTest")
                dependsOn("desugar${variantName}AndroidTestFileDependencies")
            }
        }

        // The passkey provider APK is consumed by androidTestUtil as a plain file, so nothing in
        // the dependency graph builds it. Every instrumented-test task needs it on disk first.
        project.tasks.matching { it.name.endsWith("AndroidTest") }.configureEach {
            if (!project.providers
                    .gradleProperty("logdate.skipPasskeyTestProvider")
                    .map(String::toBoolean)
                    .getOrElse(false)
            ) {
                dependsOn(":tools:passkey-test-provider:assembleDebug")
            }
        }
    }

    private fun configureUninstallGuard(project: Project) {
        project.afterEvaluate {
            project.tasks.matching { it.name.startsWith("uninstall") }.configureEach {
                enabled = false
                doFirst {
                    throw GradleException(
                        "Uninstall tasks are disabled to protect app data on connected devices. " +
                            "Install the variant already on the device to upgrade in place: debug and " +
                            "dogfood have different applicationIds and signing keys, so neither can " +
                            "replace the other.",
                    )
                }
            }
        }
    }

    private fun configureLocalGoogleServices(project: Project) {
        val release = project.extensions.getByType(LogDateReleaseExtension::class.java)
        val baseApplicationId = release.applicationId
        val debugApplicationIdSuffix = release.debugApplicationIdSuffix

        val writeLocalGoogleServices =
            project.tasks.register<Exec>("writeLocalGoogleServices") {
                description = "Regenerates the placeholder google-services.json for the applicationIds being built."
                val config =
                    project.layout.projectDirectory
                        .file("google-services.json")
                        .asFile
                onlyIf { !config.exists() || config.readText().contains("logdate-local-stub") }
                environment("LOGDATE_APPLICATION_ID", baseApplicationId)
                environment("LOGDATE_APPLICATION_ID_EXTRA", "$baseApplicationId$debugApplicationIdSuffix")
                commandLine("bash", project.rootProject.file("scripts/write-local-google-services.sh").absolutePath)
            }

        project.tasks.matching { it.name.startsWith("process") && it.name.endsWith("GoogleServices") }.configureEach {
            dependsOn(writeLocalGoogleServices)
        }
    }

    private fun patterns(property: Provider<String>): List<String> =
        property.orNull
            ?.split(',')
            ?.map(String::trim)
            ?.filter(String::isNotEmpty)
            .orEmpty()
}
