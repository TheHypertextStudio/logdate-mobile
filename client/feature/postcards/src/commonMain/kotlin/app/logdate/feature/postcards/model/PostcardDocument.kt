package app.logdate.feature.postcards.model

import kotlinx.datetime.LocalDate
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlin.time.Instant
import kotlin.uuid.Uuid

/**
 * Everything someone placed on a canvas, and what it is exported as.
 *
 * One canvas makes postcards and carousels. Its elements (photos, words, ink, shapes and stickers) sit in
 * canvas units on a surface with no edges, and [frame] marks the part that becomes images.
 *
 * This document is serialized to JSON for persistence. The [version] field enables
 * forward-compatible schema evolution.
 *
 * @param version Schema version. Version 2 added [frame], photo sizes and presentation, and [day].
 * @param title Name the person gave it, or empty.
 * @param sourceMomentRef The moment it was started from, when there is one.
 * @param day The day it is about, which is where it shows up again. Null when it covers no single day.
 * @param year The year it looks back on. Null when it is not about a whole year.
 * @param caption Words that go with the finished images when they are shared. They are never drawn on them.
 * @param background What fills the canvas behind the elements.
 * @param backgroundDrawing Ink and shapes drawn on the background itself. They lie under every element and can't
 * be picked up, only erased.
 * @param elements Everything on the canvas, drawn in [CanvasElement.zIndex] order.
 */
@Serializable
data class PostcardDocument(
    val version: Int = CURRENT_VERSION,
    val id: Uuid,
    val title: String,
    val createdAt: Instant,
    val modifiedAt: Instant,
    val sourceMomentRef: Uuid? = null,
    val day: LocalDate? = null,
    val year: Int? = null,
    val caption: String = "",
    val frame: CanvasFrame = CanvasFrame(),
    val background: CanvasBackground = CanvasBackground.SolidColor("#FFFFFF"),
    val backgroundDrawing: List<CanvasElement> = emptyList(),
    val elements: List<CanvasElement> = emptyList(),
) {
    /** Whether nobody has put anything here yet. */
    val isBlank: Boolean
        get() = elements.isEmpty() && backgroundDrawing.isEmpty() && background !is CanvasBackground.Photo

    companion object {
        const val CURRENT_VERSION = 2

        /**
         * Shared Json instance for serializing/deserializing PostcardDocuments.
         * Uses `ignoreUnknownKeys` so documents from newer app versions
         * can still be read by older versions.
         */
        val json: Json = Json { ignoreUnknownKeys = true }
    }
}
