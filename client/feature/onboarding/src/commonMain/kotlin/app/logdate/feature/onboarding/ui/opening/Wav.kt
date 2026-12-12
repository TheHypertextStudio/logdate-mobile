package app.logdate.feature.onboarding.ui.opening

/** Where the samples of a 16-bit PCM WAV clip are, and how fast they play. */
internal class Wav(
    val sampleRate: Int,
    val offset: Int,
    val length: Int,
) {
    companion object {
        /** Reads a RIFF WAV header, or null when [bytes] are not one. */
        fun parse(bytes: ByteArray): Wav? {
            if (bytes.size < HEADER || bytes.ascii(0) != "RIFF" || bytes.ascii(8) != "WAVE") return null
            var at = 12
            var sampleRate = 0
            while (at + 8 <= bytes.size) {
                val id = bytes.ascii(at)
                val size = bytes.int(at + 4)
                val body = at + 8
                if (id == "fmt ") sampleRate = bytes.int(body + 4)
                if (id ==
                    "data"
                ) {
                    return if (sampleRate > 0) Wav(sampleRate, body, minOf(size, bytes.size - body)) else null
                }
                at = body + size + (size and 1)
            }
            return null
        }

        private const val HEADER = 44

        private fun ByteArray.ascii(at: Int) = (at until at + 4).map { this[it].toInt().toChar() }.joinToString("")

        private fun ByteArray.int(at: Int) =
            (this[at].toInt() and 0xff) or
                ((this[at + 1].toInt() and 0xff) shl 8) or
                ((this[at + 2].toInt() and 0xff) shl 16) or
                ((this[at + 3].toInt() and 0xff) shl 24)
    }
}
