plugins {
    alias(libs.plugins.app.logdate.compose.feature)
}

kotlin {
    android {
        namespace = "app.logdate.client.feature.print"
        androidResources {
            enable = true
        }
    }

    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            // Project dependencies
            implementation(projects.client.datastore)
            implementation(projects.client.media)
            implementation(projects.client.repository)
            implementation(projects.client.sensor)
            implementation(projects.client.stickerKit)
            implementation(projects.client.ui)
            implementation(projects.client.util)
            implementation(projects.shared.model)
            // Compose
            implementation(libs.compose.material.icons.extended)
            implementation(libs.compose.ui)
            implementation(libs.compose.ui.tooling.preview)
            // Navigation
            implementation(libs.nav3.runtime)
            // Core
            implementation(libs.kotlinx.serialization.core)
            implementation(libs.kotlinx.serialization.json)
            // External
            implementation(libs.coil.compose)
            implementation(libs.material.color.utilities)
        }
        getByName("desktopTest").dependencies {
            implementation(libs.compose.ui.test)
            implementation(libs.compose.desktop)
        }
        androidMain.dependencies {
            implementation(libs.compose.ui.tooling.preview)
            implementation(libs.koin.android)
            implementation(libs.androidx.activity.compose)
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.ui.tooling)
}
