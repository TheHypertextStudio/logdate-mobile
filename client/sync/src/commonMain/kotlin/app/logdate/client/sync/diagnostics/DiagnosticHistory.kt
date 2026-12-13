package app.logdate.client.sync.diagnostics

import app.logdate.shared.model.diagnostics.DiagnosticOutcome
import app.logdate.shared.model.diagnostics.DiagnosticReportCodec
import app.logdate.shared.model.diagnostics.SyncDiagnosticEvent
import app.logdate.shared.model.diagnostics.SyncDiagnosticReport
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.uuid.Uuid

/** This storage must be separate from operational queues and excluded from OS backup. */
interface DiagnosticStorage {
    suspend fun read(): String?

    suspend fun write(value: String)

    suspend fun clear()
}

@Serializable
private data class StoredDiagnostic(
    val capturedAt: Long,
    val event: SyncDiagnosticEvent,
)

@Serializable
private data class StoredHistory(
    val events: List<StoredDiagnostic> = emptyList(),
    val dropped: Int = 0,
)

/**
 * Keeps the recent sync diagnostics that a report can include, and nothing more.
 *
 * Every event rewrites the whole history, so the history stays small: no more events than a report
 * holds and twice a report's size in bytes. A larger history only cost memory and garbage
 * collection on every sync event, and could run the app out of memory.
 */
class DiagnosticHistory(
    private val storage: DiagnosticStorage,
    private val nowMillis: () -> Long,
    private val maxBytes: Int = 2 * DiagnosticReportCodec.MAX_REPORT_BYTES,
    private val maxEvents: Int = DiagnosticReportCodec.MAX_EVENTS,
) {
    init {
        require(maxBytes >= 128)
        require(maxEvents >= 1)
    }

    private val mutex = Mutex()
    private val json = Json { coerceInputValues = true }
    private var history: StoredHistory? = null

    suspend fun append(
        event: SyncDiagnosticEvent,
        verbose: Boolean = false,
    ) {
        mutex.withLock {
            try {
                DiagnosticReportCodec.validateEvent(event)
                val current = load()
                val retained =
                    if (!verbose &&
                        current.events
                            .lastOrNull()
                            ?.event
                            ?.canCoalesceWith(event) == true
                    ) {
                        current.events.dropLast(1) + StoredDiagnostic(nowMillis(), event)
                    } else {
                        current.events + StoredDiagnostic(nowMillis(), event)
                    }
                persistSafely(current.copy(events = retained))
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                history = (history ?: StoredHistory()).let { it.copy(dropped = increment(it.dropped)) }
            }
        }
    }

    suspend fun report(): SyncDiagnosticReport =
        mutex.withLock {
            val current = load()
            val retained = current.events.filter { it.capturedAt >= nowMillis() - RETENTION_MS }
            if (retained.size != current.events.size) persistSafely(current.copy(events = retained))
            val aliases = mutableMapOf<String, String>()
            val start = retained.firstOrNull()?.capturedAt ?: nowMillis()
            var report =
                SyncDiagnosticReport(
                    reportId = Uuid.random().toString(),
                    events =
                        retained.takeLast(DiagnosticReportCodec.MAX_EVENTS).map { stored ->
                            stored.event.copy(
                                elapsedMs = (stored.capturedAt - start).coerceAtLeast(0),
                                recordAlias = stored.event.recordAlias?.let { aliases.getOrPut(it) { Uuid.random().toString() } },
                            )
                        },
                    droppedEvents =
                        (
                            current.dropped.toLong() +
                                (retained.size - DiagnosticReportCodec.MAX_EVENTS).coerceAtLeast(
                                    0,
                                )
                        ).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
                )
            if (runCatching { DiagnosticReportCodec.encode(report) }.isFailure) report = largestEncodableTail(report)
            report
        }

    suspend fun maintain() =
        mutex.withLock {
            val current = load()
            val retained = current.events.filter { it.capturedAt >= nowMillis() - RETENTION_MS }
            if (retained.size != current.events.size) persistSafely(current.copy(events = retained))
        }

    suspend fun recordDrops(count: Int) {
        if (count <= 0) return
        mutex.withLock {
            val current = load()
            val total = (current.dropped.toLong() + count).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
            persistSafely(current.copy(dropped = total))
        }
    }

    suspend fun clear() {
        mutex.withLock {
            try {
                storage.clear()
                history = StoredHistory()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                throw IllegalStateException("DIAGNOSTIC_HISTORY_CLEAR_FAILED")
            }
        }
    }

    private suspend fun load(): StoredHistory {
        history?.let { return it }
        return try {
            val raw = storage.read()
            // Histories written before the smaller limit can be larger; they are trimmed below.
            require(raw == null || raw.length <= MAX_READ_CHARS)
            (raw?.let { json.decodeFromString<StoredHistory>(it) } ?: StoredHistory()).also { stored ->
                require(stored.dropped >= 0)
                stored.events.forEach { DiagnosticReportCodec.validateEvent(it.event) }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            StoredHistory(dropped = 1)
        }.let { stored ->
            val retained = stored.events.filter { it.capturedAt >= nowMillis() - RETENTION_MS }
            val lastByAttempt = retained.filter { it.event.attemptId != null }.associateBy { it.event.attemptId }
            val interrupted =
                lastByAttempt.values.filter { it.event.outcome == DiagnosticOutcome.STARTED }.map {
                    StoredDiagnostic(nowMillis(), it.event.copy(outcome = DiagnosticOutcome.INTERRUPTED))
                }
            val recovered = stored.copy(events = retained + interrupted)
            val (limited, encoded) = bounded(recovered)
            history = limited
            val changed =
                retained.size != stored.events.size ||
                    interrupted.isNotEmpty() ||
                    limited.events.size != recovered.events.size
            if (changed) writeEncodedSafely(limited, encoded)
            requireNotNull(history)
        }
    }

    /** The newest events that fit the limits, encoded once for the write that follows. */
    private fun bounded(value: StoredHistory): Pair<StoredHistory, String> {
        val unexpired = value.copy(events = value.events.filter { it.capturedAt >= nowMillis() - RETENTION_MS })
        val retained = unexpired.trimmed((unexpired.events.size - maxEvents).coerceAtLeast(0))
        val encoded = json.encodeToString(retained)
        if (utf8Size(encoded) <= maxBytes || retained.events.isEmpty()) return retained to encoded
        var low = 1
        var high = retained.events.size
        while (low < high) {
            val middle = (low + high) / 2
            if (utf8Size(json.encodeToString(retained.trimmed(middle))) > maxBytes) low = middle + 1 else high = middle
        }
        val limited = retained.trimmed(low)
        return limited to json.encodeToString(limited)
    }

    private fun StoredHistory.trimmed(count: Int): StoredHistory =
        if (count <= 0) {
            this
        } else {
            copy(
                events = events.drop(count),
                dropped = (dropped.toLong() + count).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            )
        }

    /** Drops the fewest oldest events that let [report] encode within the report limits. */
    private fun largestEncodableTail(report: SyncDiagnosticReport): SyncDiagnosticReport {
        fun dropping(count: Int) =
            report.copy(
                events = report.events.drop(count),
                droppedEvents = (report.droppedEvents.toLong() + count).coerceAtMost(Int.MAX_VALUE.toLong()).toInt(),
            )
        if (report.events.isEmpty()) return report
        var low = 1
        var high = report.events.size
        while (low < high) {
            val middle = (low + high) / 2
            if (runCatching { DiagnosticReportCodec.encode(dropping(middle)) }.isFailure) low = middle + 1 else high = middle
        }
        return dropping(low)
    }

    private suspend fun persistSafely(value: StoredHistory) {
        val (limited, encoded) = bounded(value)
        writeEncodedSafely(limited, encoded)
    }

    private suspend fun writeEncodedSafely(
        limited: StoredHistory,
        encoded: String,
    ) {
        history = limited
        try {
            storage.write(encoded)
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            history = limited.copy(dropped = increment(limited.dropped))
        }
    }

    private fun increment(value: Int): Int = if (value == Int.MAX_VALUE) value else value + 1

    private fun SyncDiagnosticEvent.canCoalesceWith(next: SyncDiagnosticEvent): Boolean =
        (attemptId != null || operationId != null || runId != null) &&
            outcome in setOf(DiagnosticOutcome.QUEUED, DiagnosticOutcome.STARTED) &&
            phase == next.phase &&
            outcome == next.outcome &&
            runId == next.runId &&
            operationId == next.operationId &&
            attemptId == next.attemptId &&
            reason == next.reason &&
            action == next.action

    private companion object {
        const val RETENTION_MS = 7 * 24 * 60 * 60 * 1000L

        /** The most an older, larger history can hold; reading it once lets it be trimmed instead of lost. */
        const val MAX_READ_CHARS = 2 * 1024 * 1024
    }
}

/** The UTF-8 size of [value], without copying it into a byte array. */
internal fun utf8Size(value: String): Int {
    var size = 0
    var index = 0
    while (index < value.length) {
        val char = value[index]
        val pair = char.isHighSurrogate() && index + 1 < value.length && value[index + 1].isLowSurrogate()
        size +=
            when {
                char.code < 0x80 -> 1
                char.code < 0x800 -> 2
                pair -> 4
                else -> 3
            }
        index += if (pair) 2 else 1
    }
    return size
}
