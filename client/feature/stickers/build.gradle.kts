plugins {
    alias(libs.plugins.app.logdate.compose.feature)
}

kotlin {
    android {
        namespace = "app.logdate.client.feature.stickers"
    }

    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            // Project dependencies
            api(projects.client.stickerKit)
            implementation(projects.client.media)
            // Core
            implementation(libs.okio)
        }
        androidMain.dependencies {
            implementation(libs.koin.android)
            implementation(libs.mlkit.subject.segmentation)
            implementation(libs.play.services.base)
            implementation(libs.kotlinx.coroutines.play.services)
        }
        iosMain.dependencies {
            implementation(projects.client.feature.stickersVision)
        }
        findByName("androidHostTest")?.dependencies {
            implementation(libs.kotlin.test.junit)
            implementation(libs.mockk)
        }
    }
}
