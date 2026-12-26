package app.logdate.client.media.storage

/** Returns every durable reference that must keep local media alive. Errors must fail collection. */
fun interface MediaOwnerCensus {
    suspend fun references(): Set<String>

    /**
     * Which of [fileNames] any saved record mentions, wherever it is. A second check beside
     * [references], so a record the census does not know about still keeps its media.
     */
    suspend fun mentioned(fileNames: Set<String>): Set<String> = emptySet()
}
