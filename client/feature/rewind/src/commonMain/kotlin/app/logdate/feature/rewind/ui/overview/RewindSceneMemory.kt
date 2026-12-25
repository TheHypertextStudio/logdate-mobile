package app.logdate.feature.rewind.ui.overview

import app.logdate.shared.model.RewindContent
import app.logdate.ui.media.spokenMediaWords

/** Read-only samples of the week's original memories, without generated cover copy. */
sealed interface RewindSceneMemory {
    data class Visual(
        val uri: String,
        /** What it shows and its caption, read aloud and never drawn. */
        val words: String? = null,
        val isVideo: Boolean = false,
    ) : RewindSceneMemory

    data class Writing(
        val text: String,
    ) : RewindSceneMemory

    data class Recording(
        val durationMs: Long,
        val transcript: String?,
    ) : RewindSceneMemory
}

internal fun List<RewindContent>.toSceneMemories(): List<RewindSceneMemory> {
    val originals =
        filter {
            it is RewindContent.Image ||
                it is RewindContent.Video ||
                it is RewindContent.TextNote ||
                it is RewindContent.AudioNote
        }.distinctBy { it.sourceId }
    val visuals =
        originals
            .filter { it is RewindContent.Image || it is RewindContent.Video }
            .sortedByDescending { it.significanceScore }
            .take(2)
    val writing = originals.filterIsInstance<RewindContent.TextNote>().firstOrNull { it.content.isNotBlank() }
    val recording = originals.filterIsInstance<RewindContent.AudioNote>().firstOrNull()
    return (visuals + listOfNotNull(writing, recording) + originals)
        .distinctBy { it.sourceId }
        .take(4)
        .map {
            when (it) {
                is RewindContent.Image -> {
                    RewindSceneMemory.Visual(it.uri, spokenMediaWords(it.altText, it.caption).ifEmpty { null })
                }

                is RewindContent.Video -> {
                    RewindSceneMemory.Visual(it.uri, spokenMediaWords(it.altText, it.caption).ifEmpty { null }, isVideo = true)
                }

                is RewindContent.TextNote -> {
                    RewindSceneMemory.Writing(it.content.take(600) + if (it.content.length > 600) "…" else "")
                }

                is RewindContent.AudioNote -> {
                    RewindSceneMemory.Recording(
                        it.durationMs,
                        it.transcript.textOrEmpty
                            .take(180)
                            .ifBlank { null },
                    )
                }

                else -> {
                    error("Only original memories enter a weekly scene")
                }
            }
        }
}
