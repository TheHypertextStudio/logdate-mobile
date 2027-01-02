package app.logdate

import org.gradle.api.DefaultTask
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.tasks.CacheableTask
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.OutputDirectory
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.jetbrains.kotlin.gradle.dsl.KotlinMultiplatformExtension

/**
 * Generates `GeneratedSpeechModelCatalog.kt` into `client/media`'s `commonMain`
 * source set directly from `config/speech/models.json`.
 */
@CacheableTask
abstract class GenerateSpeechModelCatalogTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val catalogFile: RegularFileProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @TaskAction
    fun generate() {
        val input = catalogFile.get().asFile
        val catalog = loadSpeechModelCatalog(input)
        val outDir = outputDirectory.get().asFile.resolve("app/logdate/client/media/audio/models")
        outDir.mkdirs()
        outDir.resolve("GeneratedSpeechModelCatalog.kt").writeText(renderCatalogSource(catalog))
    }

    private fun renderCatalogSource(catalog: SpeechModelCatalogFile): String {
        val entries = catalog.models.joinToString(",\n") { renderEntry(it).prependIndent("                ") }
        return """
            package app.logdate.client.media.audio.models

            /**
             * Generated from `config/speech/models.json`. Do not edit by hand.
             */
            object GeneratedSpeechModelCatalog {
                val manifest: SpeechModelManifest =
                    SpeechModelManifest(
                        schemaVersion = ${catalog.schemaVersion},
                        models =
                            listOf(
            $entries,
                            ),
                    )
            }
            """.trimIndent() + "\n"
    }

    private fun renderEntry(entry: CatalogSpeechModelEntry): String =
        buildString {
            appendLine("SpeechModelSpec(")
            appendLine("    id = ${kotlinString(entry.id)},")
            appendLine("    slot = ${kotlinString(entry.slot)},")
            appendLine("    bundledOnAndroid = ${entry.bundledOnAndroid},")
            appendLine("    assetName = ${entry.assetName?.let(::kotlinString) ?: "null"},")
            appendLine("    url = ${kotlinString(entry.url)},")
            appendLine("    sha256 = ${entry.sha256?.let(::kotlinString) ?: "null"},")
            appendLine("    minRamBytes = ${entry.minRamBytes}L,")
            appendLine("    featureDim = ${entry.featureDim},")
            appendLine("    requiredFiles = ${kotlinStringList(entry.requiredFiles)},")
            appendLine("    excludePatterns = ${kotlinStringList(entry.excludePatterns)},")
            appendLine("    languages = ${kotlinStringList(entry.languages)},")
            appendLine("    runtime = ${kotlinString(entry.runtime)},")
            appendLine("    architecture = ${renderArchitecture(entry.architecture)},")
            append(")")
        }

    private fun renderArchitecture(arch: CatalogArchitecture): String =
        when (arch.type) {
            "online-transducer" -> "SpeechModelArchitecture.OnlineTransducer"
            "nemo-transducer" -> "SpeechModelArchitecture.NemoTransducer"
            "whisper" -> "SpeechModelArchitecture.Whisper"
            "sense-voice" -> "SpeechModelArchitecture.SenseVoice"
            "moonshine" -> "SpeechModelArchitecture.Moonshine"
            "silero-vad" -> "SpeechModelArchitecture.SileroVad"
            "audio-tagging" -> "SpeechModelArchitecture.AudioTagging"
            "custom" -> "SpeechModelArchitecture.Custom(${kotlinString(requireNotNull(arch.name))})"
            else -> error("Unsupported speech model architecture type '${arch.type}' in config/speech/models.json")
        }

    private fun kotlinString(value: String): String =
        buildString(value.length + 2) {
            append('"')
            for (ch in value) {
                when (ch) {
                    '\\' -> append("\\\\")
                    '"' -> append("\\\"")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    '$' -> append("\\$")
                    else -> append(ch)
                }
            }
            append('"')
        }

    private fun kotlinStringList(values: List<String>): String =
        if (values.isEmpty()) {
            "emptyList()"
        } else {
            "listOf(${values.joinToString(", ", transform = ::kotlinString)})"
        }
}

class SpeechModelCatalogPlugin : Plugin<Project> {
    override fun apply(project: Project) {
        val outputDir = project.layout.buildDirectory.dir("generated/speech-catalog/kotlin")
        val catalog =
            project.rootProject.layout.projectDirectory
                .file(SPEECH_MODEL_CATALOG_RELATIVE_PATH)
        val task =
            project.tasks.register("generateSpeechModelCatalog", GenerateSpeechModelCatalogTask::class.java) {
                group = "speech"
                description = "Generates GeneratedSpeechModelCatalog.kt from config/speech/models.json"
                catalogFile.set(catalog)
                outputDirectory.set(outputDir)
            }
        project.pluginManager.withPlugin("org.jetbrains.kotlin.multiplatform") {
            val kmp = project.extensions.getByType(KotlinMultiplatformExtension::class.java)
            kmp.sourceSets.named("commonMain") {
                kotlin.srcDir(task.flatMap { it.outputDirectory })
            }
        }
    }
}
