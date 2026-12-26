package app.logdate.ui.audio

import app.logdate.client.awareness.daylight.DaylightClassifier
import app.logdate.client.awareness.daylight.DaylightPeriod
import app.logdate.client.media.audio.SoundSample
import app.logdate.client.media.audio.asSound
import app.logdate.ui.audio.extraction.AmplitudeExtractor
import io.github.aakira.napier.Napier
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext
import kotlin.time.Instant

internal fun waveformStorageKey(
    audioUri: String,
    durationMs: Long,
): String = "waveform-v3:${audioUri.length}:$audioUri:$durationMs"

/** Where loudness was kept before waveforms knew the voice's pitch. */
internal fun loudnessStorageKey(
    audioUri: String,
    durationMs: Long,
): String = "waveform-v2:${audioUri.length}:$audioUri:$durationMs"

/** Every level, then every lift. */
internal fun List<SoundSample>.packed(): List<Float> = map { it.level } + map { it.lift }

/** The samples in a [packed] list, or null if it is damaged. */
internal fun List<Float>.unpackedSound(): List<SoundSample>? {
    val count = size / 2
    if (isEmpty() || size % 2 != 0) return null
    val samples = List(count) { SoundSample(level = this[it], lift = this[it + count]) }
    return samples.takeIf { all -> all.all { it.level in 0f..1f && it.lift in -1f..1f } }
}

/**
 * Processed audio context containing all derived data for visualization.
 *
 * @param amplitudes How loud and how high the recording is, moment by moment
 * @param daylightPeriod Time-of-day classification
 */
data class AudioContext(
    val amplitudes: List<SoundSample>,
    val daylightPeriod: DaylightPeriod,
)

/**
 * Processes audio files to extract context for visualization.
 *
 * Orchestrates:
 * - Waveform extraction and caching
 * - Daylight classification
 *
 * Results are cached using [WaveformStorage] to avoid re-processing
 * on subsequent loads.
 */
class AudioContextProcessor(
    private val amplitudeExtractor: AmplitudeExtractor,
    private val waveformStorage: WaveformStorage,
    private val daylightClassifier: DaylightClassifier = DaylightClassifier(),
    private val coroutineContext: CoroutineContext = Dispatchers.Default,
) {
    private data class MediaKey(
        val uri: String,
        val durationMs: Long,
    )

    private val completed = MutableStateFlow<Map<MediaKey, List<SoundSample>>>(emptyMap())

    /** Last complete samples for a mounted recording, available before asynchronous cache IO. */
    fun cachedAmplitudes(
        audioUri: String,
        durationMs: Long,
    ): List<SoundSample>? = completed.value[MediaKey(audioUri, durationMs)]

    private fun retain(
        audioUri: String,
        durationMs: Long,
        amplitudes: List<SoundSample>,
    ) {
        if (amplitudes.isEmpty()) return
        val key = MediaKey(audioUri, durationMs)
        completed.update { previous ->
            val recent =
                previous
                    .filterKeys { it != key }
                    .entries
                    .toList()
                    .takeLast(63)
                    .associate { it.toPair() }
            recent + (key to amplitudes.toList())
        }
    }

    private suspend fun cacheAmplitudes(
        audioUri: String,
        durationMs: Long,
        amplitudes: List<SoundSample>,
    ) {
        retain(audioUri, durationMs, amplitudes)
        try {
            waveformStorage.save(waveformStorageKey(audioUri, durationMs), amplitudes.packed())
            waveformStorage.delete(loudnessStorageKey(audioUri, durationMs))
            waveformStorage.delete(audioUri)
            Napier.d { "Cached waveform for $audioUri" }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Napier.w(error) { "Failed to cache waveform for $audioUri" }
        }
    }

    private suspend fun loadCached(
        audioUri: String,
        durationMs: Long,
    ): List<SoundSample>? = readStored(waveformStorageKey(audioUri, durationMs))?.unpackedSound()

    /**
     * The loudness kept by an older version of LogDate, which didn't listen for pitch. It draws the
     * waveform until the recording has been read again, or for good when its audio isn't here.
     */
    private suspend fun loadLoudness(
        audioUri: String,
        durationMs: Long,
    ): List<SoundSample>? =
        (readStored(loudnessStorageKey(audioUri, durationMs)) ?: readStored(audioUri))
            ?.takeIf { levels -> levels.isNotEmpty() && levels.all { it in 0f..1f } }
            ?.asSound()

    private suspend fun readStored(key: String): List<Float>? =
        try {
            waveformStorage.load(key)
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            Napier.w(error) { "Ignoring a damaged waveform cache; original audio is unchanged" }
            null
        }

    /**
     * Processes an audio file and returns its context for visualization.
     *
     * If waveform data is cached, it will be loaded from storage.
     * Otherwise, the audio file is decoded and amplitudes are extracted
     * and cached for future use.
     *
     * @param audioUri URI of the audio file
     * @param durationMs Duration of the audio in milliseconds
     * @param createdAt When the audio was recorded
     * @param latitude Latitude where recorded (null if unavailable)
     * @param longitude Longitude where recorded (null if unavailable)
     * @return AudioContext with all derived data for visualization
     */
    suspend fun process(
        audioUri: String,
        durationMs: Long,
        createdAt: Instant,
        latitude: Double?,
        longitude: Double?,
    ): AudioContext =
        withContext(coroutineContext) {
            Napier.d { "Processing audio context for $audioUri" }

            val amplitudes = loadOrExtractAmplitudes(audioUri, durationMs)
            val daylightPeriod = classifyDaylightPeriod(createdAt, latitude, longitude)

            Napier.d { "Audio context processed: ${amplitudes.size} amplitudes, $daylightPeriod" }

            AudioContext(
                amplitudes = amplitudes,
                daylightPeriod = daylightPeriod,
            )
        }

    /**
     * Loads only a recording's waveform amplitudes, from memory, disk or decoding, without the
     * daylight work of [process]. For small previews that draw bars alone.
     */
    suspend fun amplitudes(
        audioUri: String,
        durationMs: Long,
    ): List<SoundSample> = withContext(coroutineContext) { loadOrExtractAmplitudes(audioUri, durationMs) }

    /**
     * Processes an audio file progressively, emitting context updates as the waveform
     * decodes. The first emission carries the daylight period plus any
     * cached amplitudes (or empty if uncached) so the UI can paint immediately; later
     * emissions refresh the amplitudes as decoding fills in.
     *
     * On cache hit, only one emission is sent — the cached waveform is already complete.
     * On cache miss, the underlying extractor's progressive flow drives multiple emissions,
     * and the final amplitudes are written back to [WaveformStorage].
     */
    fun processProgressively(
        audioUri: String,
        durationMs: Long,
        createdAt: Instant,
        latitude: Double?,
        longitude: Double?,
    ): Flow<AudioContext> =
        flow {
            Napier.d { "Processing audio context progressively for $audioUri" }

            val daylightPeriod = classifyDaylightPeriod(createdAt, latitude, longitude)

            val cached = cachedAmplitudes(audioUri, durationMs) ?: loadCached(audioUri, durationMs)
            if (cached != null) {
                retain(audioUri, durationMs, cached)
                Napier.d { "Loaded cached waveform for $audioUri" }
                emit(
                    AudioContext(
                        amplitudes = cached,
                        daylightPeriod = daylightPeriod,
                    ),
                )
                return@flow
            }

            // First emission: an empty waveform, or an older one without pitch, but the daylight
            // period is set so the player paints immediately while decoding runs.
            val loudness = loadLoudness(audioUri, durationMs).orEmpty()
            emit(
                AudioContext(
                    amplitudes = loudness,
                    daylightPeriod = daylightPeriod,
                ),
            )

            if (isRemoteAudio(audioUri)) return@flow
            var lastSnapshot: List<SoundSample> = emptyList()
            amplitudeExtractor
                .extractAmplitudesProgressively(audioUri)
                .collect { snapshot ->
                    lastSnapshot = snapshot
                    // An older waveform is already whole, so only the finished reading replaces it.
                    if (loudness.isEmpty()) emit(AudioContext(snapshot, daylightPeriod))
                }

            if (lastSnapshot.isNotEmpty()) {
                if (loudness.isNotEmpty()) emit(AudioContext(lastSnapshot, daylightPeriod))
                cacheAmplitudes(audioUri, durationMs, lastSnapshot)
            }
        }.flowOn(coroutineContext)

    /**
     * Loads cached amplitudes or extracts them from the audio file.
     */
    private suspend fun loadOrExtractAmplitudes(
        audioUri: String,
        durationMs: Long,
    ): List<SoundSample> {
        (cachedAmplitudes(audioUri, durationMs) ?: loadCached(audioUri, durationMs))?.let { cached ->
            retain(audioUri, durationMs, cached)
            Napier.d { "Loaded cached waveform for $audioUri" }
            return cached
        }

        if (isRemoteAudio(audioUri)) return loadLoudness(audioUri, durationMs).orEmpty()
        Napier.d { "Extracting amplitudes from $audioUri" }
        val amplitudes = amplitudeExtractor.extractAmplitudes(audioUri)

        if (amplitudes.isNotEmpty()) {
            cacheAmplitudes(audioUri, durationMs, amplitudes)
        }

        return amplitudes.ifEmpty { loadLoudness(audioUri, durationMs).orEmpty() }
    }

    /**
     * Builds an initial context for immediate display while waveform extraction runs.
     *
     * The daylight period is derived from the recording timestamp and location —
     * fast operations that don't require audio decoding. Amplitudes are empty
     * and will be populated once [process] completes in the background.
     */
    fun buildInitialContext(
        createdAt: Instant,
        latitude: Double?,
        longitude: Double?,
    ): AudioContext {
        val daylightPeriod = classifyDaylightPeriod(createdAt, latitude, longitude)
        return AudioContext(
            amplitudes = emptyList(),
            daylightPeriod = daylightPeriod,
        )
    }

    private fun isRemoteAudio(uri: String): Boolean =
        uri.startsWith("https://", ignoreCase = true) || uri.startsWith("http://", ignoreCase = true)

    private fun classifyDaylightPeriod(
        createdAt: Instant,
        latitude: Double?,
        longitude: Double?,
    ): DaylightPeriod =
        if (latitude != null && longitude != null) {
            daylightClassifier.classify(createdAt, latitude, longitude)
        } else {
            daylightClassifier.classifyWithoutLocation(createdAt)
        }

    /**
     * Clears cached waveform data for an audio file.
     *
     * Call this when the audio file is deleted.
     */
    suspend fun clearCache(audioUri: String) {
        val knownKeys = completed.value.keys.filter { it.uri == audioUri }
        completed.update { rows -> rows.filterKeys { it.uri != audioUri } }
        try {
            waveformStorage.delete(audioUri)
            knownKeys.forEach {
                waveformStorage.delete(waveformStorageKey(it.uri, it.durationMs))
                waveformStorage.delete(loudnessStorageKey(it.uri, it.durationMs))
            }
            Napier.d { "Cleared waveform cache for $audioUri" }
        } catch (e: Exception) {
            Napier.w(e) { "Failed to clear waveform cache for $audioUri" }
        }
    }
}
