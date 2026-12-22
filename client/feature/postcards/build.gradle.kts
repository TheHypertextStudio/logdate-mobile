plugins {
    alias(libs.plugins.app.logdate.compose.feature)
}

kotlin {
    android {
        namespace = "app.logdate.client.feature.postcards"
        androidResources {
            enable = true
        }
    }

    jvm("desktop")

    sourceSets {
        commonMain.dependencies {
            // Project dependencies
            implementation(projects.shared.model)
            implementation(projects.client.ui)
            implementation(projects.client.datastore)
            implementation(projects.client.domain)
            implementation(projects.client.repository)
            implementation(projects.client.media)
            implementation(projects.client.sharing)
            implementation(projects.client.util)
            // Compose
            implementation(libs.nav3.runtime)
            implementation(libs.compose.material.icons.extended)
            implementation(libs.material3.adaptive)
            implementation(libs.compose.ui)
            implementation(libs.compose.ui.tooling.preview)
            // Core
            implementation(libs.kotlinx.serialization.core)
            implementation(libs.kotlinx.serialization.json)
            // External
            implementation(libs.coil.compose)
        }
        getByName("desktopTest").dependencies {
            implementation(libs.compose.ui.test)
            implementation(libs.compose.desktop)
        }
        findByName("androidHostTest")?.dependencies {
            implementation(libs.androidx.test.core)
            implementation(libs.robolectric)
            implementation(libs.kotlin.test)
            implementation(libs.kotlin.test.junit)
            implementation(libs.kotlinx.coroutines.test)
        }
        androidMain.dependencies {
            implementation(libs.compose.ui.tooling.preview)
            implementation(libs.koin.android)
        }
    }
}

dependencies {
    androidRuntimeClasspath(libs.compose.ui.tooling)
}
