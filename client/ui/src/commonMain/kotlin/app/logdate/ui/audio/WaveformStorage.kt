package app.logdate.ui.audio

/**
 * Keeps the numbers a waveform is drawn from, so a recording is read only once.
 *
 * Waveform data is stored as binary packed floats in the cache directory,
 * not in the database, to avoid bloating the database with large BLOB data.
 * Typical size: ~2.4KB per recording (300 levels and 300 lifts * 4 bytes).
 */
interface WaveformStorage {
    /**
     * Saves waveform amplitudes for an audio file.
     *
     * @param audioUri The URI of the audio file (used as key)
     * @param amplitudes The packed values, which this never looks inside
     */
    suspend fun save(
        audioUri: String,
        amplitudes: List<Float>,
    )

    /**
     * Loads waveform amplitudes for an audio file.
     *
     * @param audioUri The URI of the audio file
     * @return The amplitudes if found, null otherwise
     */
    suspend fun load(audioUri: String): List<Float>?

    /**
     * Checks if waveform data exists for an audio file.
     */
    suspend fun exists(audioUri: String): Boolean

    /**
     * Deletes waveform data for an audio file.
     */
    suspend fun delete(audioUri: String)
}
