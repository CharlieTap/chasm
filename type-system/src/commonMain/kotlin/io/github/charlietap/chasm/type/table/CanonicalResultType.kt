package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class CanonicalResultType(private val words: IntArray) {

    constructor(word: TypeWord) : this(intArrayOf(word.bits))

    val size: Int
        get() = words.size

    operator fun get(index: Int): TypeWord {
        return TypeWord(words[index])
    }

    operator fun plus(word: TypeWord): CanonicalResultType {
        return CanonicalResultType(words + word.bits)
    }

    companion object {
        val Empty = CanonicalResultType(IntArray(0))
    }
}
