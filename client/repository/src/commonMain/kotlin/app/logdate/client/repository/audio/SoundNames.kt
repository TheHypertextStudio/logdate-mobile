package app.logdate.client.repository.audio

/**
 * The sounds worth naming a recording after, most certain first, in everyday words.
 *
 * The recognizer hears hundreds of kinds of sound and names several for the same thing, so close kinds
 * share a name ("Chirp" and "Tweet" are both birds). Speech is left out, because the words say more, and
 * so are descriptions of the room or the microphone.
 */
fun List<AudioTag>.soundNames(limit: Int = Int.MAX_VALUE): List<String> =
    asSequence()
        .filter { it.confidence >= SURE_ENOUGH }
        .sortedByDescending { it.confidence }
        .map { it.soundName.substringBefore(',').trim() }
        .filterNot { name -> name.isEmpty() || NOT_A_NAME.any { name.startsWith(it, ignoreCase = true) } }
        .map { name -> EVERYDAY_NAMES[name.lowercase()] ?: name }
        .distinct()
        .take(limit)
        .toList()

/** Whether someone talking is the clearest sound here, so the words are what matters. */
fun List<AudioTag>.isMostlySpeech(): Boolean =
    maxByOrNull { it.confidence }?.soundName?.let { name -> SPEECH.any { name.startsWith(it, ignoreCase = true) } } == true

private const val SURE_ENOUGH = .4f

private val SPEECH = listOf("Speech", "Male speech", "Female speech", "Child speech", "Conversation", "Narration")

private val NOT_A_NAME =
    SPEECH +
        listOf(
            "Silence",
            "Noise",
            "Sound effect",
            "Inside",
            "Outside",
            "Wind noise",
            "Static",
            "Mains hum",
            "White noise",
            "Pink noise",
            "Echo",
            "Reverberation",
        )

private val EVERYDAY_NAMES =
    listOf(
        "Birds" to listOf("bird", "bird vocalization", "chirp", "tweet", "squawk"),
        "Rain" to listOf("raindrop", "rain on surface"),
        "Thunder" to listOf("thunderstorm"),
        "Waves" to listOf("ocean"),
        "Running water" to listOf("stream", "trickle"),
        "Traffic" to listOf("vehicle", "car", "car passing by", "motor vehicle (road)", "traffic noise"),
        "Train" to listOf("rail transport", "railroad car"),
        "Crowd" to listOf("hubbub", "chatter"),
        "Dishes" to listOf("cutlery", "dishes"),
        "Insects" to listOf("insect"),
        "Crickets" to listOf("cricket"),
        "Dog" to listOf("bark", "bow-wow", "domestic animals"),
        "Cat" to listOf("meow", "purr"),
        "Music" to listOf("musical instrument"),
    ).flatMap { (everyday, kinds) -> kinds.map { it to everyday } }.toMap()
