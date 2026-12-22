package app.logdate.feature.stickers.vision

import kotlinx.cinterop.alloc
import kotlinx.cinterop.autoreleasepool
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.value
import platform.darwin.KERN_SUCCESS
import platform.darwin.TASK_VM_INFO
import platform.darwin.TASK_VM_INFO_COUNT
import platform.darwin.mach_msg_type_number_tVar
import platform.darwin.mach_task_self_
import platform.darwin.task_info
import platform.darwin.task_vm_info
import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi
import kotlin.test.Test
import kotlin.test.assertTrue

@OptIn(NativeRuntimeApi::class)
class VisionSessionMemoryTest {
    private val fixture = fixturePath("subject-photo.jpg")

    @Test
    fun `memory stays bounded across sessions`() {
        repeat(WARM_UP_SESSIONS) { maskOnce() }
        GC.collect()
        val before = physicalFootprint()

        repeat(SESSIONS) {
            maskOnce()
            GC.collect()
        }

        val growth = physicalFootprint() - before
        // A leaked scaled mask is one 32-bit float per pixel; a leak per session would grow by about twice this bound.
        val bound = SESSIONS * PHOTO_PIXELS * Float.SIZE_BYTES / 2
        assertTrue(growth < bound, "grew by ${growth / MEGABYTE} MB over $SESSIONS sessions (bound ${bound / MEGABYTE} MB)")
    }

    private fun maskOnce() {
        autoreleasepool {
            checkNotNull(VisionImageLoader.load(fixture)).use { raster ->
                VisionForegroundSession.run(raster).getOrThrow().use { session ->
                    session.mask(session.instanceLabels.toSet()).getOrThrow()
                }
            }
        }
    }

    private companion object {
        const val WARM_UP_SESSIONS = 2
        const val SESSIONS = 20
        const val PHOTO_PIXELS = 1200L * 900L
        const val MEGABYTE = 1_000_000L
    }
}

private fun physicalFootprint(): Long =
    memScoped {
        val info = alloc<task_vm_info>()
        val count = alloc<mach_msg_type_number_tVar>().apply { value = TASK_VM_INFO_COUNT }
        val result = task_info(mach_task_self_, TASK_VM_INFO.toUInt(), info.ptr.reinterpret(), count.ptr)
        check(result == KERN_SUCCESS) { "task_info failed with $result" }
        info.phys_footprint.toLong()
    }
