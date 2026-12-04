package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.compiled.format.DataRow
import io.github.charlietap.chasm.compiled.format.MemoryStep
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.declarations.DataSegmentDeclaration
import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.SharedStatus

internal class MemoryStepPlanner(
    private val memories: List<MemoryType>,
    private val importedMemoryCount: Int,
    private val values: ValueSourcePlanner,
    private val payload: PayloadWriter,
    private val referenced: ReferencedSegments,
) {

    private val steps = ArrayList<MemoryStep>()
    private val rows = ArrayList<DataRow>()
    private val written = HashMap<Int, Long>()
    private val unknownWrites = HashSet<Int>()
    private var open: OpenChunk? = null

    fun plan(segments: List<DataSegmentDeclaration>): MemoryPlan {

        segments.forEachIndexed { index, segment ->
            val bytes = segment.bytes
            when (val mode = segment.mode) {
                DataSegmentDeclaration.Mode.Passive -> passive(index, bytes)
                is DataSegmentDeclaration.Mode.Active -> active(index, mode, bytes)
            }
        }

        close()

        return MemoryPlan(steps, rows)
    }

    private fun passive(
        index: Int,
        bytes: ByteArray,
    ) {
        if (referenced.referencesData(index)) {
            close()
            rows += DataRow(index, payload.append(bytes), bytes.size)
        }
    }

    private fun active(
        index: Int,
        mode: DataSegmentDeclaration.Mode.Active,
        bytes: ByteArray,
    ) {

        val memory = mode.memoryIndex.idx.toInt()
        val start = values.constant(mode.offset)?.toInt()?.toLong()

        if (start == null || !inBounds(memory, start, bytes.size)) {
            separateCopy(index, memory, mode, bytes)
            return
        }

        if (bytes.isEmpty()) {
            row(index, payload.size, 0)
            return
        }

        val chunk = open

        if (chunk != null && extendsChunk(chunk, memory, start)) {
            payload.zeros((start - chunk.end).toInt())
            row(index, payload.append(bytes), bytes.size)
            chunk.end = start + bytes.size
            return
        }

        close()

        val firstRow = rows.size
        val location = payload.append(bytes)
        row(index, location, bytes.size)
        open = OpenChunk(memory, start, location, start + bytes.size, firstRow)
    }

    private fun separateCopy(
        index: Int,
        memory: Int,
        mode: DataSegmentDeclaration.Mode.Active,
        bytes: ByteArray,
    ) {

        close()
        unknownWrites += memory

        val firstRow = rows.size
        val location = payload.append(bytes)
        row(index, location, bytes.size)

        steps += MemoryStep(
            memory = memory,
            offset = values.source(mode.offset),
            payloadOffset = location,
            size = bytes.size,
            firstRow = firstRow,
            rowCount = rows.size - firstRow,
        )
    }

    private fun extendsChunk(
        chunk: OpenChunk,
        memory: Int,
        start: Long,
    ): Boolean {

        if (chunk.memory != memory) {
            return false
        }

        val gap = start - chunk.end
        if (gap == 0L) {
            return true
        }

        return gap in 1..MAXIMUM_GAP_BYTES && memory !in unknownWrites && chunk.end >= (written[memory] ?: 0L)
    }

    private fun inBounds(
        memory: Int,
        start: Long,
        size: Int,
    ): Boolean {

        val defined = memory - importedMemoryCount
        if (defined < 0) {
            return false
        }

        val type = memories[defined]
        if (type.addressType != AddressType.I32 || type.shared != SharedStatus.Unshared) {
            return false
        }

        val limit = type.limits.min.toLong() * PAGE_BYTES

        return start >= 0 && start + size <= limit
    }

    private fun row(
        index: Int,
        location: Long,
        size: Int,
    ) {
        if (referenced.referencesData(index)) {
            rows += DataRow(index, location, size)
        }
    }

    private fun close() {

        val chunk = open ?: return
        val size = (chunk.end - chunk.start).toInt()

        open = null
        steps += MemoryStep(
            memory = chunk.memory,
            offset = ValueSource.Bits(chunk.start),
            payloadOffset = chunk.location,
            size = size,
            firstRow = chunk.firstRow,
            rowCount = rows.size - chunk.firstRow,
        )
        written[chunk.memory] = maxOf(written[chunk.memory] ?: 0L, chunk.end)
    }

    private class OpenChunk(
        val memory: Int,
        val start: Long,
        val location: Long,
        var end: Long,
        val firstRow: Int,
    )

    private companion object {
        const val PAGE_BYTES = 65_536L
        const val MAXIMUM_GAP_BYTES = 64L
    }
}

internal class MemoryPlan(
    val steps: List<MemoryStep>,
    val rows: List<DataRow>,
)
