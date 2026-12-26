package app.logdate.client.repository.audio

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.uuid.Uuid

class SoundNamesTest {
    @Test
    fun `sounds are named in everyday words with the most certain first`() {
        assertEquals(
            listOf("Rain", "Birds"),
            heard("Bird vocalization, bird call, bird song" to .6f, "Rain" to .9f, "Chirp, tweet" to .5f, "Raindrop" to .8f).soundNames(),
        )
    }

    @Test
    fun `speech rooms and guesses do not name a recording`() {
        assertEquals(
            emptyList(),
            heard("Female speech, woman speaking" to .9f, "Inside, small room" to .8f, "Wind noise (microphone)" to .7f, "Train" to .3f)
                .soundNames(),
        )
    }

    @Test
    fun `only the most certain sounds are kept`() {
        assertEquals(
            listOf("Music", "Crowd"),
            heard("Hubbub, speech noise" to .5f, "Music" to .8f, "Clapping" to .45f).soundNames(limit = 2),
        )
    }

    @Test
    fun `a story told over music is mostly speech and a song is not`() {
        assertTrue(heard("Music" to .5f, "Speech" to .9f).isMostlySpeech())
        assertFalse(heard("Music" to .9f, "Speech" to .5f).isMostlySpeech())
        assertFalse(heard().isMostlySpeech())
    }

    private fun heard(vararg sounds: Pair<String, Float>) =
        sounds.map { (name, confidence) -> AudioTag(Uuid.NIL, name, confidence, startMs = 0, durationMs = 5_000) }
}
