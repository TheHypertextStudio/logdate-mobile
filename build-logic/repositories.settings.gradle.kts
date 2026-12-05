// The repositories every LogDate build resolves dependencies from. Both the full build's settings and
// the server container build's settings apply this file, so the container resolves the server from
// exactly the repositories the full build is checked against. It lives in build-logic because the
// container build copies that directory. Google's repository serves only the groups Google
// publishes.
dependencyResolutionManagement {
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
        mavenCentral()
    }
}
