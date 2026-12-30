package app.logdate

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
import java.io.File

internal data class CatalogArchitecture(
    val type: String,
    val name: String? = null,
)

internal data class CatalogSpeechModelEntry(
    val id: String,
    val slot: String,
    val bundledOnAndroid: Boolean,
    val assetName: String?,
    val url: String,
    val sha256: String?,
    val minRamBytes: Long,
    val requiredFiles: List<String>,
    val excludePatterns: List<String>,
    val languages: List<String>,
    val runtime: String,
    val architecture: CatalogArchitecture,
) {
    fun toBundledSpeechModel(): SpeechModel {
        val requiredAssetName =
            checkNotNull(assetName) { "Bundled Android speech model '$id' must declare assetName" }
        val requiredSha256 =
            checkNotNull(sha256) { "Bundled Android speech model '$id' must declare sha256" }
        return SpeechModel(
            url = url,
            assetName = requiredAssetName,
            sha256 = requiredSha256,
            excludePatterns = excludePatterns,
        )
    }
}

internal data class SpeechModelCatalogFile(
    val schemaVersion: Int,
    val models: List<CatalogSpeechModelEntry>,
) {
    fun bundledAndroidModels(): List<SpeechModel> =
        models
            .filter { it.bundledOnAndroid }
            .map(CatalogSpeechModelEntry::toBundledSpeechModel)
}

internal object SpeechModelCatalogLoader {
    const val CATALOG_RELATIVE_PATH = "config/speech/models.json"

    fun load(catalogFile: File): SpeechModelCatalogFile {
        check(catalogFile.isFile) { "Speech model catalog not found: ${catalogFile.absolutePath}" }
        return parse(catalogFile.readText(Charsets.UTF_8))
    }

    fun loadFromProject(projectDir: File): SpeechModelCatalogFile = load(findCatalogFile(projectDir))

    fun findCatalogFile(startDir: File): File {
        var current: File? = startDir.absoluteFile
        while (current != null) {
            val candidate = current.resolve(CATALOG_RELATIVE_PATH)
            if (candidate.isFile) return candidate
            current = current.parentFile
        }
        error("Could not locate $CATALOG_RELATIVE_PATH starting from ${startDir.absolutePath}")
    }

    fun parse(jsonText: String): SpeechModelCatalogFile {
        val root = Json.parseToJsonElement(jsonText).jsonObject
        val schemaVersion = root.requireInt("schemaVersion")
        val models = root.requireArray("models").map { parseEntry(it.jsonObject) }
        val duplicateIds = models.groupBy { it.id }.filterValues { it.size > 1 }.keys
        check(duplicateIds.isEmpty()) { "Duplicate speech model ids in catalog: ${duplicateIds.joinToString()}" }
        return SpeechModelCatalogFile(schemaVersion = schemaVersion, models = models)
    }

    private fun parseEntry(obj: JsonObject): CatalogSpeechModelEntry {
        val archObj = obj.requireObject("architecture")
        val archType = archObj.requireString("type")
        val archName = archObj.optionalString("name")
        if (archType == "custom") {
            check(!archName.isNullOrBlank()) { "Custom architecture for model '${obj.requireString("id")}' must declare name" }
        }
        return CatalogSpeechModelEntry(
            id = obj.requireString("id"),
            slot = obj.requireString("slot"),
            bundledOnAndroid = obj.requireBoolean("bundledOnAndroid"),
            assetName = obj.optionalString("assetName"),
            url = obj.requireString("url"),
            sha256 = obj.optionalString("sha256"),
            minRamBytes = obj.requireLong("minRamBytes"),
            requiredFiles = obj.requireStringList("requiredFiles"),
            excludePatterns = obj.requireStringList("excludePatterns"),
            languages = obj.requireStringList("languages"),
            runtime = obj.requireString("runtime"),
            architecture = CatalogArchitecture(type = archType, name = archName),
        )
    }

    private fun JsonObject.requireString(key: String): String =
        (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: error("Missing or non-string field '$key' in speech model catalog")

    private fun JsonObject.optionalString(key: String): String? =
        when (val value = this[key]) {
            null, JsonNull -> null
            is JsonPrimitive -> value.contentOrNull
            else -> error("Expected string or null for field '$key' in speech model catalog")
        }

    private fun JsonObject.requireBoolean(key: String): Boolean = getValue(key).jsonPrimitive.boolean

    private fun JsonObject.requireInt(key: String): Int = getValue(key).jsonPrimitive.int

    private fun JsonObject.requireLong(key: String): Long = getValue(key).jsonPrimitive.long

    private fun JsonObject.requireArray(key: String): JsonArray = getValue(key).jsonArray

    private fun JsonObject.requireObject(key: String): JsonObject = getValue(key).jsonObject

    private fun JsonObject.requireStringList(key: String): List<String> = requireArray(key).map { it.stringContent() }

    private fun JsonElement.stringContent(): String =
        (this as? JsonPrimitive)?.takeIf { it.isString }?.content
            ?: error("Expected string element in speech model catalog array")
}
