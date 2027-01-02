package app.logdate.client.media.audio.models

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.boolean
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * Runtime architecture identifier for a local speech model package.
 *
 * Engine builders dispatch on this sealed type rather than inspecting model IDs
 * or hardcoded directory names.
 */
sealed interface SpeechModelArchitecture {
    data object OnlineTransducer : SpeechModelArchitecture

    data object NemoTransducer : SpeechModelArchitecture

    data object Whisper : SpeechModelArchitecture

    data object SenseVoice : SpeechModelArchitecture

    data object Moonshine : SpeechModelArchitecture

    data object SileroVad : SpeechModelArchitecture

    data object AudioTagging : SpeechModelArchitecture

    data class Custom(
        val name: String,
    ) : SpeechModelArchitecture
}

/**
 * Declarative descriptor for a single downloadable or bundled local speech model.
 *
 * [slot] is an opaque string key owned by the backend runtime (for example
 * `"streaming"`, `"refinement"`, `"vad"`, or `"tagging"` for the current local
 * backend). Higher layers stay unaware of slot topology.
 */
data class SpeechModelSpec(
    val id: String,
    val slot: String,
    val bundledOnAndroid: Boolean,
    val assetName: String?,
    val url: String,
    val sha256: String?,
    val minRamBytes: Long = 0L,
    val featureDim: Int = 80,
    val requiredFiles: List<String>,
    val excludePatterns: List<String> = emptyList(),
    val languages: List<String> = emptyList(),
    val runtime: String,
    val architecture: SpeechModelArchitecture,
) {
    /** File name extracted from [url], useful for single-file raw downloads. */
    val fileName: String
        get() = url.substringAfterLast('/')
}

/** Versioned collection of local speech model descriptors. */
data class SpeechModelManifest(
    val schemaVersion: Int,
    val models: List<SpeechModelSpec>,
) {
    /** Returns all models belonging to the opaque [slot] key. */
    fun modelsForSlot(slot: String): List<SpeechModelSpec> = models.filter { it.slot == slot }

    /**
     * Selects the highest-tier model for [slot] whose [SpeechModelSpec.minRamBytes]
     * fits within [deviceRamBytes], falling back to the lowest-requirement model in
     * that slot when no entry satisfies the RAM budget.
     */
    fun selectForSlot(
        slot: String,
        deviceRamBytes: Long = 0L,
    ): SpeechModelSpec? {
        val candidates = modelsForSlot(slot)
        if (candidates.isEmpty()) return null
        return candidates
            .filter { it.minRamBytes <= deviceRamBytes }
            .maxByOrNull { it.minRamBytes }
            ?: candidates.minByOrNull { it.minRamBytes }
    }

    /** Returns the model with the given [id], or null if absent. */
    fun findById(id: String): SpeechModelSpec? = models.firstOrNull { it.id == id }
}

/** Source of the active [SpeechModelManifest]. */
interface SpeechModelManifestSource {
    /** Synchronous access to the currently active manifest (compiled or cached). */
    fun currentManifest(): SpeechModelManifest

    /** Loads the latest manifest; remote/signed sources can override this. */
    suspend fun loadManifest(): SpeechModelManifest = currentManifest()
}

/** Default source backed by the manifest compiled from `config/speech/models.json`. */
object CompiledSpeechModelManifestSource : SpeechModelManifestSource {
    override fun currentManifest(): SpeechModelManifest = GeneratedSpeechModelCatalog.manifest
}

/**
 * JSON-backed manifest source ready for future signed remote manifests.
 * Falls back to [fallback] until a valid payload is loaded.
 */
class JsonSpeechModelManifestSource(
    private val fetchJson: suspend () -> String,
    private val fallback: SpeechModelManifestSource = CompiledSpeechModelManifestSource,
) : SpeechModelManifestSource {
    private var cached: SpeechModelManifest? = null

    override fun currentManifest(): SpeechModelManifest = cached ?: fallback.currentManifest()

    override suspend fun loadManifest(): SpeechModelManifest {
        val parsed = parseSpeechModelManifest(fetchJson())
        cached = parsed
        return parsed
    }
}

/** Strict JSON parser for `config/speech/models.json` and compatible remote manifests. */
fun parseSpeechModelManifest(jsonText: String): SpeechModelManifest {
    val root = Json.parseToJsonElement(jsonText).jsonObject
    val schemaVersion = root.requireInt("schemaVersion")
    val models = root.requireArray("models").map { parseManifestSpec(it.jsonObject) }
    val duplicateIds = models.groupBy { it.id }.filterValues { it.size > 1 }.keys
    require(duplicateIds.isEmpty()) { "Duplicate speech model ids in manifest: ${duplicateIds.joinToString()}" }
    return SpeechModelManifest(schemaVersion = schemaVersion, models = models)
}

private fun parseManifestSpec(obj: JsonObject): SpeechModelSpec =
    SpeechModelSpec(
        id = obj.requireString("id"),
        slot = obj.requireString("slot"),
        bundledOnAndroid = obj.requireBoolean("bundledOnAndroid"),
        assetName = obj.optionalString("assetName"),
        url = obj.requireString("url"),
        sha256 = obj.optionalString("sha256"),
        minRamBytes = obj.requireLong("minRamBytes"),
        featureDim = parseFeatureDim(obj),
        requiredFiles = obj.requireStringList("requiredFiles"),
        excludePatterns = obj.requireStringList("excludePatterns"),
        languages = obj.requireStringList("languages"),
        runtime = obj.requireString("runtime"),
        architecture = parseManifestArchitecture(obj.requireObject("architecture"), obj.requireString("id")),
    )

private fun parseManifestArchitecture(
    obj: JsonObject,
    modelId: String,
): SpeechModelArchitecture =
    when (val type = obj.requireString("type")) {
        "online-transducer" -> {
            SpeechModelArchitecture.OnlineTransducer
        }

        "nemo-transducer" -> {
            SpeechModelArchitecture.NemoTransducer
        }

        "whisper" -> {
            SpeechModelArchitecture.Whisper
        }

        "sense-voice" -> {
            SpeechModelArchitecture.SenseVoice
        }

        "moonshine" -> {
            SpeechModelArchitecture.Moonshine
        }

        "silero-vad" -> {
            SpeechModelArchitecture.SileroVad
        }

        "audio-tagging" -> {
            SpeechModelArchitecture.AudioTagging
        }

        "custom" -> {
            val name = obj.optionalString("name")
            require(!name.isNullOrBlank()) { "Custom architecture for model '$modelId' must declare name" }
            SpeechModelArchitecture.Custom(name)
        }

        else -> {
            throw IllegalArgumentException("Unknown architecture type '$type' for model '$modelId'")
        }
    }

private fun JsonObject.requireString(key: String): String =
    (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
        ?: throw IllegalArgumentException("Missing or non-string field '$key' in speech model manifest")

private fun JsonObject.optionalString(key: String): String? =
    when (val value = this[key]) {
        null, JsonNull -> null
        is JsonPrimitive -> value.contentOrNull
        else -> throw IllegalArgumentException("Expected string or null for field '$key' in speech model manifest")
    }

private fun JsonObject.requireBoolean(key: String): Boolean = getValue(key).jsonPrimitive.boolean

private fun JsonObject.requireInt(key: String): Int = getValue(key).jsonPrimitive.int

private fun JsonObject.optionalInt(key: String): Int? =
    when (val value = this[key]) {
        null, JsonNull -> null
        is JsonPrimitive -> value.int
        else -> throw IllegalArgumentException("Expected integer or null for field '$key' in speech model manifest")
    }

private fun parseFeatureDim(obj: JsonObject): Int {
    val featureDim = obj.optionalInt("featureDim") ?: 80
    require(featureDim > 0) { "Speech model '${obj.requireString("id")}' must declare a positive featureDim" }
    return featureDim
}

private fun JsonObject.requireLong(key: String): Long = getValue(key).jsonPrimitive.long

private fun JsonObject.requireArray(key: String): JsonArray = getValue(key).jsonArray

private fun JsonObject.requireObject(key: String): JsonObject = getValue(key).jsonObject

private fun JsonObject.requireStringList(key: String): List<String> = requireArray(key).map { it.stringContent() }

private fun JsonElement.stringContent(): String =
    (this as? JsonPrimitive)?.takeIf { it.isString }?.content
        ?: throw IllegalArgumentException("Expected string element in speech model manifest array")
