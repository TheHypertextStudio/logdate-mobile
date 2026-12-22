plugins {
    alias(libs.plugins.app.logdate.compose.feature)
}

kotlin {
    android {
        namespace = "app.logdate.client.feature.stickers"
        androidResources {
            enable = true
        }
    }

    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            // Project dependencies
            api(projects.client.stickerKit)
            implementation(projects.shared.model)
            implementation(projects.client.ui)
            implementation(projects.client.repository)
            implementation(projects.client.media)
            // Compose
            implementation(libs.compose.ui)
            implementation(libs.androidx.lifecycle.runtime.compose)
            implementation(libs.nav3.runtime)
            // Core
            implementation(libs.kotlinx.serialization.core)
            implementation(libs.okio)
        }
        androidMain.dependencies {
            implementation(libs.androidx.activity.compose)
            implementation(libs.koin.android)
            implementation(libs.mlkit.subject.segmentation)
            implementation(libs.play.services.base)
            implementation(libs.kotlinx.coroutines.play.services)
        }
        iosMain.dependencies {
            implementation(projects.client.feature.stickersVision)
        }
        getByName("desktopTest").dependencies {
            implementation(libs.compose.ui.test)
            implementation(libs.compose.desktop)
        }
        findByName("androidHostTest")?.dependencies {
            implementation(libs.kotlin.test.junit)
            implementation(libs.mockk)
        }
    }
}
