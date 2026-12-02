package io.github.charlietap.chasm.compiler.backend.analysis

internal class BlockWorklist(
    blocks: Int,
) {
    private val levels: Array<LongArray>
    private var current = -1

    init {

        var depth = 1
        var words = (blocks + 63) ushr 6
        while (words > 1) {
            words = (words + 63) ushr 6
            depth++
        }

        var bits = blocks
        levels = Array(depth) { _ ->
            bits = (bits + 63) ushr 6
            LongArray(maxOf(bits, 1))
        }
    }

    fun add(block: Int) {

        var index = block
        for (level in levels) {
            val word = index ushr 6
            val before = level[word]
            level[word] = before or (1L shl index)
            if (before != 0L) {
                return
            }
            index = word
        }
    }

    fun next(): Int {

        var block = find(current + 1)
        if (block < 0) {
            block = find(0)
        }
        if (block < 0) {
            return -1
        }

        remove(block)
        current = block

        return block
    }

    private fun remove(block: Int) {

        var index = block
        for (level in levels) {
            val word = index ushr 6
            val after = level[word] and (1L shl index).inv()
            level[word] = after
            if (after != 0L) {
                return
            }
            index = word
        }
    }

    private fun find(from: Int): Int {

        var index = from
        var depth = 0
        while (true) {
            val level = levels[depth]
            val word = index ushr 6
            if (word >= level.size) {
                return -1
            }
            val bits = level[word] and (-1L shl index)
            if (bits != 0L) {
                index = (word shl 6) + bits.countTrailingZeroBits()
                break
            }
            if (depth == levels.size - 1) {
                return -1
            }
            index = word + 1
            depth++
        }

        while (depth > 0) {
            depth--
            index = (index shl 6) + levels[depth][index].countTrailingZeroBits()
        }

        return index
    }
}
