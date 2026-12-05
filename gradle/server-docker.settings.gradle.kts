@file:Suppress("UnstableApiUsage")

rootProject.name = "LogDateServerDocker"
enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")

pluginManagement {
    includeBuild("build-logic")
    includeBuild("shared/atproto-lexicon-gradle-plugin")
    repositories {
        google {
            mavenContent {
                includeGroupAndSubgroups("androidx")
                includeGroupAndSubgroups("com.android")
                includeGroupAndSubgroups("com.google")
            }
        }
        // Google's mirror of Maven Central comes first: Maven Central rate-limits shared CI runners
        // (HTTP 429). Maven Central stays as the fallback for releases the mirror hasn't copied yet.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "MavenCentralMirror"
        }
        // The Plugin Portal comes before Maven Central: plugin markers live only on the portal, and a
        // 429 from Maven Central fails resolution instead of falling through to the next repository.
        gradlePluginPortal()
        mavenCentral()
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
}

// The full build and the server's container build resolve from the same repositories.
apply(from = "build-logic/repositories.settings.gradle.kts")

include(":client:util")

include(":server")

include(":shared:atproto-crypto")
include(":shared:atproto-syntax")
include(":shared:atproto-identity")
include(":shared:atproto-oauth-client")
include(":shared:atproto-xrpc")
include(":shared:atproto-repo")
include(":shared:atproto-plc")
include(":shared:atproto-lexicon")
include(":shared:atproto-pds")
include(":shared:atproto-pds-runtime")
include(":shared:atproto-oauth-client")
include(":shared:config")
include(":shared:model")
include(":shared:lexicon")
include(":shared:space")
