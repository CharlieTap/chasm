package io.github.charlietap.klaas.internal.code

import io.github.charlietap.klaas.internal.grown
import io.github.charlietap.klaas.internal.putU16

internal class FrameTable {

    private var records = IntArray(RECORD * 64)

    var count = 0
        private set

    private var sealed = 0

    private var types = IntArray(256)
    private var typeCount = 0

    private var layoutStarts = IntArray(16)
    private var layoutSizes = IntArray(16)
    var layoutCount = 1
        private set

    var objectSites = IntArray(64)
        private set

    var objectSiteCount = 0
        private set

    private var typeEntries = 0

    private var parametersDefined = false
    private var startsUninitialized = false

    fun reset() {
        count = 0
        sealed = 0
        typeCount = 0
        layoutCount = 1
        typeEntries = 0
        parametersDefined = false
        startsUninitialized = false
    }

    fun startWithUninitializedThis() {
        startsUninitialized = true
    }

    fun seal(): Int {
        sealed = count
        return count
    }

    fun declare(): Int {
        if (layoutCount == layoutStarts.size) {
            layoutStarts = layoutStarts.grown(layoutCount + 1)
            layoutSizes = layoutSizes.grown(layoutCount + 1)
        }
        layoutStarts[layoutCount] = UNDEFINED
        return layoutCount++
    }

    fun needsParameters(codeLength: Int): Boolean {

        var previous = if (startsUninitialized) INITIAL else PARAMETERS
        var first = true

        for (frame in 0 until count) {
            if (!written(frame, codeLength)) {
                continue
            }
            val layout = records[frame * RECORD + 1]
            if (first && !startsUninitialized && layout != PARAMETERS) {
                return true
            }
            if (layout == PARAMETERS && (previous != PARAMETERS || records[frame * RECORD + 2] > 1)) {
                return true
            }
            previous = layout
            first = false
        }

        return false
    }

    fun defineParameters(
        source: IntArray,
        size: Int,
    ) {
        layoutStarts[PARAMETERS] = store(source, size)
        layoutSizes[PARAMETERS] = size
        parametersDefined = true
    }

    fun define(
        layout: Int,
        source: IntArray,
        size: Int,
    ) {
        require(layout in 1 until layoutCount) { "Locals do not belong to this method" }
        layoutStarts[layout] = store(source, size)
        layoutSizes[layout] = size
    }

    fun maximumLocalSlots(): Int {
        var largest = 0
        for (layout in 0 until layoutCount) {
            val defined = if (layout == PARAMETERS) parametersDefined else layoutStarts[layout] != UNDEFINED
            if (defined) {
                largest = maxOf(largest, slots(layoutStarts[layout], layoutSizes[layout]))
            }
        }
        return largest
    }

    fun store(
        source: IntArray,
        size: Int,
    ): Int {
        if (typeCount + size > types.size) {
            types = types.grown(typeCount + size)
        }
        source.copyInto(types, typeCount, 0, size)
        val start = typeCount
        typeCount += size
        return start
    }

    fun slots(
        start: Int,
        size: Int,
    ): Int {
        var slots = 0
        for (index in start until start + size) {
            slots += slotsOf(types[index])
        }
        return slots
    }

    fun add(
        position: Int,
        layout: Int,
        stackSize: Int,
        stack: Int,
    ) {

        val replaces = count > sealed && records[(count - 1) * RECORD] == position
        if (replaces) {
            count--
        }

        val at = count * RECORD
        if (at + RECORD > records.size) {
            records = records.grown(at + RECORD)
        }
        records[at] = position
        records[at + 1] = layout
        records[at + 2] = stackSize
        records[at + 3] = stack
        count++
        typeEntries += stackSize
    }

    fun position(frame: Int): Int {
        return records[frame * RECORD]
    }

    fun stackSlots(frame: Int): Int {
        val record = frame * RECORD
        return when (val size = records[record + 2]) {
            0 -> 0
            1 -> slotsOf(records[record + 3])
            else -> slots(records[record + 3], size)
        }
    }

    fun move(
        frame: Int,
        position: Int,
    ) {
        records[frame * RECORD] = position
    }

    fun sort() {
        for (frame in 1 until count) {
            var at = frame * RECORD
            while (at > 0 && records[at] < records[at - RECORD]) {
                for (field in 0 until RECORD) {
                    val held = records[at + field]
                    records[at + field] = records[at - RECORD + field]
                    records[at - RECORD + field] = held
                }
                at -= RECORD
            }
        }
    }

    fun maximumSize(): Int {
        var size = 2
        var largest = 0
        val first = if (parametersDefined) 0 else 1
        for (layout in first until layoutCount) {
            largest = maxOf(largest, layoutSizes[layout])
        }
        size += count * (7 + largest * 3) + typeEntries * 3
        return size
    }

    fun encode(
        bytes: ByteArray,
        start: Int,
        codeLength: Int,
        labels: IntArray,
    ): Int {

        objectSiteCount = 0
        var at = start + 2
        var written = 0
        var previousPosition = -1
        var previousLayout = if (startsUninitialized) INITIAL else PARAMETERS

        for (frame in 0 until count) {
            if (!written(frame, codeLength)) {
                continue
            }

            val record = frame * RECORD
            val position = records[record]
            val layout = records[record + 1]
            val stackSize = records[record + 2]
            val stack = records[record + 3]
            val delta = position - previousPosition - 1
            check(layout == PARAMETERS || layoutStarts[layout] != UNDEFINED) { "The frame at code offset $position uses locals that were never defined" }

            val difference = difference(previousLayout, layout)
            when {
                difference == 0 && stackSize == 0 && delta < 64 -> {
                    bytes[at++] = delta.toByte()
                }
                difference == 0 && stackSize == 0 -> {
                    bytes[at] = SAME_EXTENDED.toByte()
                    putU16(bytes, at + 1, delta)
                    at += 3
                }
                difference == 0 && stackSize == 1 && delta < 64 -> {
                    bytes[at] = (64 + delta).toByte()
                    at = writeVerificationType(bytes, at + 1, stack, labels, position)
                }
                difference == 0 && stackSize == 1 -> {
                    bytes[at] = SAME_ONE_EXTENDED.toByte()
                    putU16(bytes, at + 1, delta)
                    at = writeVerificationType(bytes, at + 3, stack, labels, position)
                }
                stackSize == 0 && difference in -3..-1 -> {
                    bytes[at] = (SAME_EXTENDED + difference).toByte()
                    putU16(bytes, at + 1, delta)
                    at += 3
                }
                stackSize == 0 && difference in 1..3 -> {
                    bytes[at] = (SAME_EXTENDED + difference).toByte()
                    putU16(bytes, at + 1, delta)
                    at += 3
                    val end = layoutStarts[layout] + layoutSizes[layout]
                    for (index in end - difference until end) {
                        at = writeVerificationType(bytes, at, types[index], labels, position)
                    }
                }
                else -> {
                    bytes[at] = FULL.toByte()
                    putU16(bytes, at + 1, delta)
                    val localCount = layoutSizes[layout]
                    putU16(bytes, at + 3, localCount)
                    at += 5
                    val localStart = layoutStarts[layout]
                    for (index in localStart until localStart + localCount) {
                        at = writeVerificationType(bytes, at, types[index], labels, position)
                    }
                    putU16(bytes, at, stackSize)
                    at += 2
                    if (stackSize == 1) {
                        at = writeVerificationType(bytes, at, stack, labels, position)
                    } else {
                        for (index in stack until stack + stackSize) {
                            at = writeVerificationType(bytes, at, types[index], labels, position)
                        }
                    }
                }
            }

            previousPosition = position
            previousLayout = layout
            written++
        }

        putU16(bytes, start, written)

        return if (written == 0) start else at
    }

    private fun difference(
        previous: Int,
        layout: Int,
    ): Int {

        if (previous == layout) {
            return 0
        }
        if (previous == INITIAL) {
            return UNRELATED
        }
        if (!parametersDefined && (previous == PARAMETERS || layout == PARAMETERS)) {
            return UNRELATED
        }

        val previousSize = layoutSizes[previous]
        val size = layoutSizes[layout]
        val shared = minOf(previousSize, size)
        val previousStart = layoutStarts[previous]
        val start = layoutStarts[layout]
        for (index in 0 until shared) {
            if (types[previousStart + index] != types[start + index]) {
                return UNRELATED
            }
        }

        return size - previousSize
    }

    private fun writeVerificationType(
        bytes: ByteArray,
        at: Int,
        bits: Int,
        labels: IntArray,
        position: Int,
    ): Int {

        val tag = bits and 0xFF
        bytes[at] = tag.toByte()
        if (tag < OBJECT) {
            return at + 1
        }

        if (tag == OBJECT) {
            putU16(bytes, at + 1, bits ushr 8)
            if (objectSiteCount == objectSites.size) {
                objectSites = objectSites.grown(objectSiteCount + 1)
            }
            objectSites[objectSiteCount++] = at + 1
        } else {
            val allocation = labels[bits ushr 8]
            check(allocation >= 0) { "The frame at code offset $position uses uninitialized(label) with a label that was never bound" }
            putU16(bytes, at + 1, allocation)
        }

        return at + 3
    }

    fun written(
        frame: Int,
        codeLength: Int,
    ): Boolean {
        val record = frame * RECORD
        val position = records[record]
        val superseded = frame + 1 < count && records[record + RECORD] == position
        return !superseded && position < codeLength
    }

    companion object {
        const val PARAMETERS = 0
        const val OBJECT = 7
        const val UNINITIALIZED = 8

        fun slotsOf(bits: Int): Int {
            val tag = bits and 0xFF
            return if (tag == DOUBLE || tag == LONG) 2 else 1
        }

        private const val RECORD = 4
        private const val UNDEFINED = -1
        private const val INITIAL = -2
        private const val UNRELATED = Int.MIN_VALUE
        private const val DOUBLE = 3
        private const val LONG = 4
        private const val SAME_ONE_EXTENDED = 247
        private const val SAME_EXTENDED = 251
        private const val FULL = 255
    }
}
