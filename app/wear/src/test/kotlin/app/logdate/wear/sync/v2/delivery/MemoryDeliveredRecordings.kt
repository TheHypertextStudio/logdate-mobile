package app.logdate.wear.sync.v2.delivery

import kotlin.uuid.Uuid

class MemoryDeliveredRecordings(
    vararg initial: Uuid,
) : DeliveredRecordings {
    private val ids = initial.toMutableSet()

    override fun markDelivered(noteId: Uuid) {
        ids += noteId
    }

    override fun all(): Set<Uuid> = ids.toSet()

    override fun forget(noteId: Uuid) {
        ids -= noteId
    }
}
