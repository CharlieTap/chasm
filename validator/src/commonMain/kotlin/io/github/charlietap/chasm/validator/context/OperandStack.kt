package io.github.charlietap.chasm.validator.context

import io.github.charlietap.chasm.type.table.TypeWord

internal class OperandStack {

    private var words = IntArray(256)
    private var depth = 0

    fun depth(): Int {
        return depth
    }

    fun push(word: TypeWord) {

        if (depth == words.size) {
            words = words.copyOf(depth * 2)
        }

        words[depth] = word.bits
        depth++
    }

    fun pop(): TypeWord {
        depth--
        return TypeWord(words[depth])
    }

    fun peek(distance: Int): TypeWord {
        return TypeWord(words[depth - 1 - distance])
    }

    fun clear() {
        depth = 0
    }
}
