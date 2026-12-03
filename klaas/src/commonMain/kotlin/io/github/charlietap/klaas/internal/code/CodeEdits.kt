package io.github.charlietap.klaas.internal.code

import io.github.charlietap.klaas.internal.grown
import io.github.charlietap.klaas.internal.switchPadding
import kotlin.jvm.JvmInline

@JvmInline
internal value class EditedOffset(
    private val bits: Int,
) {

    val deleted: Boolean
        get() {
            return bits < 0
        }

    val offset: Int
        get() {
            return bits
        }
}

internal class CodeEdits {

    private var edits = IntArray(RECORD * 16)

    var count = 0
        private set

    private var leaves = IntArray(LEAF * 32)
    private var leafCount = 0
    private var leafCursor = 0
    private var deletedEnd = 0
    private var scratch = ByteArray(0)
    private var output = 0
    private var sourceLength = 0

    fun reset() {
        count = 0
        leafCount = 0
        deletedEnd = 0
    }

    fun delete(
        from: Int,
        to: Int,
    ) {
        add(DELETE, from, to, 0, 0)
        if (to > deletedEnd) {
            deletedEnd = to
        }
    }

    fun overlapsDeleted(
        from: Int,
        to: Int,
    ): Boolean {
        if (from >= deletedEnd) {
            return false
        }
        for (item in 0 until count) {
            val record = item * RECORD
            if (edits[record] == DELETE && from < edits[record + 2] && edits[record + 1] < to) {
                return true
            }
        }
        return false
    }

    fun move(
        from: Int,
        to: Int,
        before: Int,
    ) {
        add(MOVE, from, to, 0, 0)
        add(INSERT, before, before, from, to)
    }

    fun padding(
        from: Int,
        to: Int,
    ) {
        add(PADDING, from, to, 0, 0)
    }

    fun apply(
        code: ByteArray,
        start: Int,
        length: Int,
    ): Int {

        sort()
        if (scratch.size < length + count * 3) {
            scratch = ByteArray(maxOf(scratch.size * 2, length + count * 3))
        }
        if (leaves.size < (count * 2 + 1) * LEAF) {
            leaves = IntArray((count * 2 + 1) * LEAF)
        }

        leafCount = 0
        output = 0
        sourceLength = length
        walk(code, start, 0, length, 0)
        appendMovedToEnd(code, start, length)
        sortLeaves()
        leafCursor = 0
        scratch.copyInto(code, start, 0, output)

        return output
    }

    fun map(offset: Int): Int {

        if (offset >= sourceLength) {
            return output
        }

        val leaf = leafOf(offset)
        val target = leaves[leaf + 2]

        return if (target < 0) target.inv() else target + offset - leaves[leaf]
    }

    fun mapEnd(offset: Int): Int {

        if (offset == 0) {
            return 0
        }

        val last = offset - 1
        if (last >= sourceLength) {
            return output
        }

        val leaf = leafOf(last)
        val target = leaves[leaf + 2]

        return if (target < 0) target.inv() else target + last - leaves[leaf] + 1
    }

    fun hole(
        from: Int,
        to: Int,
    ): Int {
        return edits[moveAt(from, to) * RECORD + 3]
    }

    fun edited(offset: Int): EditedOffset {

        if (offset >= sourceLength) {
            return EditedOffset(output)
        }

        val leaf = leafOf(offset)
        val target = leaves[leaf + 2]

        return if (target < 0) EditedOffset(DELETED_OFFSET) else EditedOffset(target + offset - leaves[leaf])
    }

    private fun leafOf(offset: Int): Int {

        val at = leafCursor
        var low: Int
        var high: Int
        var step = 1
        if (leaves[at * LEAF] <= offset) {
            low = at
            high = at + 1
            while (high < leafCount && leaves[high * LEAF] <= offset) {
                low = high
                high = low + step
                step = step shl 1
            }
            high = minOf(high, leafCount) - 1
        } else {
            high = at - 1
            low = high
            while (leaves[low * LEAF] > offset) {
                high = low - 1
                low = maxOf(0, high - step)
                step = step shl 1
            }
        }

        while (low < high) {
            val middle = (low + high + 1) ushr 1
            if (leaves[middle * LEAF] <= offset) {
                low = middle
            } else {
                high = middle - 1
            }
        }

        leafCursor = low
        return low * LEAF
    }

    private fun walk(
        code: ByteArray,
        start: Int,
        low: Int,
        high: Int,
        first: Int,
    ) {

        var cursor = low
        var item = first
        while (item < count && edits[item * RECORD + 1] < high) {
            val record = item * RECORD
            val from = edits[record + 1]
            val to = edits[record + 2]
            require(from >= cursor && to <= high) { "Code edits overlap at offset $from" }
            keep(code, start, cursor, from)
            when (edits[record]) {
                DELETE -> {
                    collapse(from, to)
                    val next = nextEditAfter(item)
                    for (inside in item + 1 until next) {
                        val kind = edits[inside * RECORD]
                        require(kind != MOVE && kind != INSERT) { "Deleted code at offset $from covers moved code or where code was moved to" }
                    }
                    item = next
                }
                MOVE -> {
                    edits[record + 3] = output
                    item = nextEditAfter(item)
                }
                INSERT -> {
                    val moved = moveAt(edits[record + 3], edits[record + 4])
                    walk(code, start, edits[record + 3], edits[record + 4], moved + 1)
                    item++
                }
                PADDING -> {
                    collapse(from, to)
                    val padding = switchPadding(output - 1)
                    scratch.fill(0, output, output + padding)
                    output += padding
                    item++
                }
            }
            cursor = to
        }

        keep(code, start, cursor, high)
    }

    private fun appendMovedToEnd(
        code: ByteArray,
        start: Int,
        length: Int,
    ) {
        for (item in 0 until count) {
            val record = item * RECORD
            if (edits[record] == INSERT && edits[record + 1] == length) {
                val moved = moveAt(edits[record + 3], edits[record + 4])
                walk(code, start, edits[record + 3], edits[record + 4], moved + 1)
            }
        }
    }

    private fun keep(
        code: ByteArray,
        start: Int,
        from: Int,
        to: Int,
    ) {
        if (to == from) {
            return
        }
        code.copyInto(scratch, output, start + from, start + to)
        addLeaf(from, to, output)
        output += to - from
    }

    private fun collapse(
        from: Int,
        to: Int,
    ) {
        if (to > from) {
            addLeaf(from, to, output.inv())
        }
    }

    private fun addLeaf(
        from: Int,
        to: Int,
        target: Int,
    ) {
        val at = leafCount * LEAF
        if (at + LEAF > leaves.size) {
            leaves = leaves.grown(at + LEAF)
        }
        leaves[at] = from
        leaves[at + 1] = to
        leaves[at + 2] = target
        leafCount++
    }

    private fun nextEditAfter(item: Int): Int {
        val to = edits[item * RECORD + 2]
        var next = item + 1
        while (next < count && edits[next * RECORD + 1] < to) {
            next++
        }
        return next
    }

    private fun moveAt(
        from: Int,
        to: Int,
    ): Int {
        for (item in 0 until count) {
            val record = item * RECORD
            if (edits[record] == MOVE && edits[record + 1] == from && edits[record + 2] == to) {
                return item
            }
        }
        error("No moved code at $from")
    }

    private fun add(
        kind: Int,
        from: Int,
        to: Int,
        first: Int,
        second: Int,
    ) {
        require(from in 0..to) { "Invalid code range: $from..$to" }
        val at = count * RECORD
        if (at + RECORD > edits.size) {
            edits = edits.grown(at + RECORD)
        }
        edits[at] = kind
        edits[at + 1] = from
        edits[at + 2] = to
        edits[at + 3] = first
        edits[at + 4] = second
        count++
    }

    private fun sort() {
        for (item in 1 until count) {
            var at = item * RECORD
            while (at > 0 && precedes(at, at - RECORD)) {
                for (field in 0 until RECORD) {
                    val held = edits[at + field]
                    edits[at + field] = edits[at - RECORD + field]
                    edits[at - RECORD + field] = held
                }
                at -= RECORD
            }
        }
    }

    private fun precedes(
        record: Int,
        other: Int,
    ): Boolean {

        val from = edits[record + 1]
        val otherFrom = edits[other + 1]
        if (from != otherFrom) {
            return from < otherFrom
        }

        val to = edits[record + 2]
        val otherTo = edits[other + 2]
        val empty = to == from
        val otherEmpty = otherTo == otherFrom
        if (empty != otherEmpty) {
            return empty
        }
        if (to != otherTo) {
            return to > otherTo
        }

        return edits[record] == DELETE && edits[other] != DELETE
    }

    private fun sortLeaves() {
        for (leaf in 1 until leafCount) {
            var at = leaf * LEAF
            while (at > 0 && leaves[at] < leaves[at - LEAF]) {
                for (field in 0 until LEAF) {
                    val held = leaves[at + field]
                    leaves[at + field] = leaves[at - LEAF + field]
                    leaves[at - LEAF + field] = held
                }
                at -= LEAF
            }
        }
    }

    private companion object {
        const val RECORD = 5
        const val LEAF = 3
        const val DELETE = 0
        const val MOVE = 1
        const val INSERT = 2
        const val PADDING = 3
        const val DELETED_OFFSET = -1
    }
}
