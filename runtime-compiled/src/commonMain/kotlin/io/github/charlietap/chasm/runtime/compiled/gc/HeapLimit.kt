package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.runtime.execution.AllocationMeter

internal interface StoreRoots {

    fun visitRoots(visitor: ReferenceVisitor)
}

internal class HeapLimit(
    private val limit: Long,
    private val meter: AllocationMeter,
    private val roots: StoreRoots,
    private val owner: GuestObjectOwner,
) {

    private var remainingAfterRefusedExit = NO_REFUSED_EXIT

    fun admitsEntry(
        references: Array<Any?>,
        parameters: IntArray,
    ): Boolean {

        val remaining = meter.remaining
        if (remaining >= 0 || remaining == remainingAfterRefusedExit) {
            return true
        }

        remainingAfterRefusedExit = NO_REFUSED_EXIT

        return remeasure(references, parameters, null)
    }

    fun admitsExit(
        references: Array<Any?>,
        results: IntArray,
        escaping: Any?,
    ): Boolean {

        if (meter.remaining >= 0) {
            return true
        }

        val admitted = remeasure(references, results, escaping)
        remainingAfterRefusedExit = if (admitted) NO_REFUSED_EXIT else meter.remaining

        return admitted
    }

    private fun remeasure(
        references: Array<Any?>,
        slots: IntArray,
        escaping: Any?,
    ): Boolean {

        val live = try {
            liveBytes(references, slots, escaping)
        } catch (_: OutOfMemoryError) {
            return false
        }

        meter.remaining = limit - live

        return live <= limit
    }

    private fun liveBytes(
        references: Array<Any?>,
        slots: IntArray,
        escaping: Any?,
    ): Long {

        val walk = LiveHeapWalk(owner)
        roots.visitRoots(walk)
        for (slot in slots) {
            walk.visit(references[slot])
        }
        walk.visit(escaping)

        return walk.liveBytes()
    }

    private companion object {
        const val NO_REFUSED_EXIT = 0L
    }
}
