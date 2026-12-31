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

    inline fun any(predicate: (TypeWord) -> Boolean): Boolean {
        for (index in 0 until size) {
            if (predicate(this[index])) {
                return true
            }
        }
        return false
    }

    inline fun forEachIndexed(action: (Int, TypeWord) -> Unit) {
        for (index in 0 until size) {
            action(index, this[index])
        }
    }

    inline fun <T> map(transform: (TypeWord) -> T): List<T> {
        return List(size) { index -> transform(this[index]) }
    }

    @InternalChasmApi
    companion object {
        val Empty = CanonicalResultType(IntArray(0))
    }
}
