import org.jetbrains.kotlin.gradle.targets.native.tasks.KotlinNativeHostTest

plugins {
    alias(libs.plugins.app.logdate.kmp.base)
}

kotlin {
    // Vision's foreground instance request does not run in the iOS Simulator; macOS host tests run it on the Mac.
    macosArm64()

    sourceSets.configureEach {
        languageSettings.optIn("kotlinx.cinterop.ExperimentalForeignApi")
        languageSettings.optIn("kotlinx.cinterop.BetaInteropApi")
    }
}

tasks.withType<KotlinNativeHostTest>().configureEach {
    environment(
        "STICKER_VISION_FIXTURES",
        layout.projectDirectory
            .dir("src/macosTest/fixtures")
            .asFile.absolutePath,
    )
}
