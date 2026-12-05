pluginManagement {
    // Inside this repository the lexicon plugin is built from its source, so the sample configures
    // before anything has been published. A project outside the repository resolves the same
    // plugin id from a Maven repository instead; see the README.
    includeBuild("../../shared/atproto-lexicon-gradle-plugin")
    repositories {
        // Google's mirror of Maven Central comes first: Maven Central rate-limits shared CI runners
        // (HTTP 429), and a 429 fails resolution instead of falling through to the next repository.
        maven("https://maven-central.storage-download.googleapis.com/maven2/") {
            name = "MavenCentralMirror"
        }
        // Plugin markers live only on the Plugin Portal.
        gradlePluginPortal()
        mavenCentral()
    }
}

rootProject.name = "atproto-consumer"
