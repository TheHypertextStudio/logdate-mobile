package app.logdate.wear.sync.v2.delivery

import kotlin.uuid.Uuid

class MemoryDeliveredRecordings(
    initial: Map<Uuid, String> = emptyMap(),
) : DeliveredRecordings {
    private val links = initial.toMutableMap()
    val released = mutableSetOf<Uuid>()

    override fun markDelivered(
        noteId: Uuid,
        linkScope: String,
    ) {
        if (noteId !in released) links[noteId] = linkScope
    }

    override fun all(): Map<Uuid, String> = links.toMap()

    override fun markReleased(noteId: Uuid) {
        links -= noteId
        released += noteId
    }

    override fun isReleased(noteId: Uuid): Boolean = noteId in released

    override fun forget(noteId: Uuid) {
        links -= noteId
        released -= noteId
    }
}
