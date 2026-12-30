package app.logdate

import org.gradle.api.Plugin
import org.gradle.api.Project
import java.io.File
import java.util.zip.ZipFile

/**
 * Verifies that debug and release Android App Bundles include the install-time
 * speech recognition dynamic feature, its native libraries, and the exact model
 * archives configured by `config/speech/models.json`.
 */
class SpeechBundleVerificationPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        registerVerification(project, "debug")
        val releaseVerification = registerVerification(project, "release")
        project.tasks.matching { it.name == "publishReleaseBundle" }.configureEach {
            dependsOn(releaseVerification)
        }
    }

    private fun registerVerification(
        project: Project,
        variantName: String,
    ) = project.tasks.register("verifySpeechRecognition${variantName.replaceFirstChar(Char::uppercase)}Bundle") {
        val bundleTaskName = "bundle${variantName.replaceFirstChar(Char::uppercase)}"
        val bundleFile = project.layout.buildDirectory.file("outputs/bundle/$variantName/android-main-$variantName.aab")
        val catalogFile =
            project.rootProject.layout.projectDirectory
                .file(SpeechModelCatalogLoader.CATALOG_RELATIVE_PATH)
        group = "verification"
        description = "Verifies that the $variantName app bundle contains the install-time speech engine."
        dependsOn(bundleTaskName)
        inputs.file(bundleFile)
        inputs.file(catalogFile)

        doLast {
            val requiredAssets =
                SpeechModelCatalogLoader
                    .load(catalogFile.asFile)
                    .bundledAndroidModels()
                    .map { it.assetName }
            verifySpeechRecognitionBundle(bundleFile.get().asFile, requiredAssets)
        }
    }
}

internal fun verifySpeechRecognitionBundle(
    artifact: File,
    requiredAssetNames: List<String> =
        SpeechModelCatalogLoader
            .loadFromProject(File("."))
            .bundledAndroidModels()
            .map { it.assetName },
) {
    check(artifact.isFile) { "Android App Bundle not found: ${artifact.absolutePath}" }

    ZipFile(artifact).use { bundle ->
        val entries = bundle.entries().asSequence().associateBy { it.name }
        val requiredEntries =
            listOf("speechrecognition/manifest/AndroidManifest.xml") +
                requiredAssetNames.map { "speechrecognition/assets/$it" }
        val missingEntries = requiredEntries.filterNot(entries::containsKey)
        check(missingEntries.isEmpty()) {
            "Speech recognition bundle entries are missing: ${missingEntries.joinToString()}"
        }

        val manifestText =
            bundle
                .getInputStream(entries.getValue("speechrecognition/manifest/AndroidManifest.xml"))
                .readBytes()
                .toString(Charsets.ISO_8859_1)
        check("install-time" in manifestText) {
            "The speechrecognition feature must use install-time delivery"
        }

        val featureDexEntries = entries.values.filter { it.name.matches(Regex("speechrecognition/dex/classes\\d*\\.dex")) }
        check(
            featureDexEntries.any { dexEntry ->
                bundle
                    .getInputStream(dexEntry)
                    .readBytes()
                    .toString(Charsets.ISO_8859_1)
                    .contains("SpeechRecognitionProvider")
            },
        ) {
            "SpeechRecognitionProvider is missing from the speechrecognition feature dex"
        }

        check(entries.keys.any { it.matches(Regex("speechrecognition/lib/.+/libsherpa-onnx-jni\\.so")) }) {
            "Sherpa-ONNX native libraries are missing from the speechrecognition feature"
        }
    }
}
