package app.logdate.client.e2e

import android.util.Log
import java.io.File
import java.util.concurrent.atomic.AtomicLong

/**
 * Samples the test process's resident memory and the device's free memory while a large transfer
 * runs, so a low-memory kill can be told apart: growth in this process's anonymous memory means the
 * app holds the data, while dirty or writeback file pages mean the device is short on RAM for the
 * disk traffic. Samples go to logcat under the `ProcessMemoryProbe` tag.
 */
class ProcessMemoryProbe(
    private val label: String,
    private val intervalMillis: Long = 1_000L,
) : AutoCloseable {
    private val baselineAnonKb = processKb("RssAnon") ?: 0L

    @Volatile private var running = true

    private val peakAnonGrowth = AtomicLong(0L)

    /** The largest growth in this process's anonymous memory seen so far, in kB. */
    val peakAnonGrowthKb: Long get() = peakAnonGrowth.get()

    private val sampler =
        Thread({
            while (running) {
                // An uncaught exception on any thread would end the whole instrumentation run.
                try {
                    sample()
                } catch (failure: Exception) {
                    Log.w(TAG, "$label could not read memory", failure)
                }
                try {
                    Thread.sleep(intervalMillis)
                } catch (_: InterruptedException) {
                    return@Thread
                }
            }
        }, "ProcessMemoryProbe-$label").apply {
            isDaemon = true
            start()
        }

    private fun sample() {
        val anon = processKb("RssAnon")
        if (anon != null) peakAnonGrowth.accumulateAndGet(anon - baselineAnonKb) { peak, next -> maxOf(peak, next) }
        val device = File("/proc/meminfo").readLines().associate { line -> line.substringBefore(':') to line.kb() }
        Log.i(
            TAG,
            "$label rssAnonKb=$anon rssFileKb=${processKb("RssFile")} swapKb=${processKb("VmSwap")} " +
                "memAvailableKb=${device["MemAvailable"]} cachedKb=${device["Cached"]} dirtyKb=${device["Dirty"]} " +
                "writebackKb=${device["Writeback"]} shmemKb=${device["Shmem"]} peakAnonGrowthKb=$peakAnonGrowthKb",
        )
    }

    override fun close() {
        running = false
        sampler.interrupt()
        sampler.join(intervalMillis * 2)
        if (!sampler.isAlive) runCatching { sample() }
    }

    private fun processKb(field: String): Long? =
        File("/proc/self/status")
            .readLines()
            .firstOrNull { it.startsWith("$field:") }
            ?.kb()

    private fun String.kb(): Long? =
        substringAfter(':')
            .trim()
            .substringBefore(' ')
            .toLongOrNull()

    private companion object {
        const val TAG = "ProcessMemoryProbe"
    }
}
