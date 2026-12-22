plugins {
    alias(libs.plugins.app.logdate.kmp.library)
    alias(libs.plugins.composeMultiplatform)
    alias(libs.plugins.compose.compiler)
}

kotlin {
    android {
        namespace = "app.logdate.client.stickerkit"
    }

    jvm("desktop")

    sourceSets {
        val desktopMain = getByName("desktopMain")
        val desktopTest = getByName("desktopTest")

        commonMain.dependencies {
            implementation(projects.shared.model)
            // Compose
            implementation(libs.compose.runtime)
            implementation(libs.compose.foundation)
            implementation(libs.compose.material3)
            implementation(libs.compose.ui)
            // Core
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.serialization.json)
            implementation(libs.okio)
            implementation(libs.napier)
            // Image loading
            implementation(libs.coil.compose)
            // Koin
            implementation(project.dependencies.platform(libs.koin.bom))
            implementation(libs.koin.core)
        }
        commonTest.dependencies {
            implementation(libs.okio.fakefilesystem)
        }
        androidMain.dependencies {
            implementation(libs.koin.android)
        }
        findByName("androidHostTest")?.dependencies {
            implementation(libs.kotlin.test.junit)
            implementation(libs.robolectric)
        }
        desktopMain.dependencies {
            implementation(libs.compose.desktop)
            implementation(libs.kotlinx.coroutines.swing)
        }
        desktopTest.dependencies {
            implementation(libs.compose.ui.test)
            implementation(libs.compose.desktop)
            // Builds an image loader the way the app does (addLocalMedia + MediaFileResolver),
            // so tests load logdate-media:// artwork through the same path as the app.
            implementation(projects.client.ui)
            implementation(projects.client.media)
        }
    }
}
