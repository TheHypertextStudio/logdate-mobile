pluginManagement {
    repositories {
        // Included builds do not inherit the root's plugin repositories.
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

dependencyResolutionManagement {
    repositories {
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

rootProject.name = "atproto-lexicon-gradle-plugin"
