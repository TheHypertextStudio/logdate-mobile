package app.logdate

import com.android.build.api.dsl.TestExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

/**
 * Shared setup for the macrobenchmark and baseline-profile modules, applied as
 * `id("app.logdate.benchmark")`.
 *
 * Applies `com.android.test` with the catalog's `compileSdk` and `minSdk`, JVM 17, the AndroidX test
 * runner and self-instrumentation. The module applies `androidx.baselineprofile` beside it, which adds the
 * `nonMinifiedRelease` type profiles are recorded on and the `benchmarkRelease` type timings are measured on.
 * Emulator errors are suppressed because benchmarks run on Gradle Managed Devices.
 *
 * A module still states its namespace, the app it measures (`targetProjectPath`), a different
 * `minSdk` when its app needs one, its managed devices and its dependencies.
 */
class BenchmarkConventionPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        with(project) {
            pluginManager.apply("com.android.test")
            extensions.configure(TestExtension::class.java) {
                compileSdk = libs.intVersion("android-compileSdk")
                libs
                    .findVersion("android-compileSdkMinor")
                    .orElse(null)
                    ?.requiredVersion
                    ?.toInt()
                    ?.let { compileSdkMinor = it }
                defaultConfig {
                    minSdk = libs.intVersion("android-minSdk")
                    testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                    testInstrumentationRunnerArguments["androidx.benchmark.suppressErrors"] = "EMULATOR"
                    // Clearing the shader cache wakes the app just before a cold start. Android 15 and later then
                    // send it BOOT_COMPLETED, which can start it again and fail the measurement.
                    testInstrumentationRunnerArguments["androidx.benchmark.dropShaders.enable"] = "false"
                }
                experimentalProperties["android.experimental.self-instrumenting"] = true
                compileOptions {
                    sourceCompatibility = JavaVersion.VERSION_17
                    targetCompatibility = JavaVersion.VERSION_17
                }
            }
            tasks.withType(KotlinJvmCompile::class.java).configureEach {
                compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
            }
        }
    }
}
