package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class RecursiveTypeWriter internal constructor(
    private val canonicalizer: TypeCanonicalizer,
) {

    var subTypeCount = 0
        private set
    var cursor = 0
        private set
    var rejection: Rejection? = null
        private set

    private var index = 0
    private var depths = IntArray(16)

    val first: Int
        get() = canonicalizer.types.size

    internal fun reset(subTypeCount: Int) {

        this.subTypeCount = subTypeCount
        cursor = canonicalizer.types.end
        index = 0
        rejection = if (canonicalizer.hasRoom(subTypeCount)) null else Rejection.TooManyTypes
    }

    fun reject(reason: Rejection) {
        if (rejection == null) {
            rejection = reason
        }
    }

    fun subType(
        kind: CompositeKind,
        final: Boolean,
        superType: Int,
    ) {

        val id = first + index
        val depth = when {
            superType == Types.NO_SUPER_TYPE -> 0
            superType == TypeWord.UNKNOWN_ID -> rejected(Rejection.UnknownType)
            superType >= id -> rejected(Rejection.SuperTypeNotEarlier)
            superType >= first -> depths[superType - first] + 1
            else -> canonicalizer.types.depth(superType) + 1
        }
        if (depth > MAX_SUB_TYPE_DEPTH) {
            reject(Rejection.SuperTypeTooDeep)
        }
        if (index == depths.size) {
            depths = depths.copyOf(index * 2)
        }
        depths[index] = depth

        val flags = if (final) Types.FINAL else 0
        val superTypeWord = if (superType == Types.NO_SUPER_TYPE) {
            TypeWord.Absent
        } else {
            TypeWord.concrete(superType, nullable = false)
        }
        put(kind.ordinal or flags)
        put(superTypeWord.bits)
    }

    fun put(word: TypeWord) {

        if (word.isUnknown) {
            reject(Rejection.UnknownType)
        }

        put(word.bits)
    }

    fun count(value: Int) {

        if (value > TypeWord.PAYLOAD) {
            reject(Rejection.TooManyParameters)
        }

        put(value)
    }

    fun endSubType() {

        index++

        val types = canonicalizer.types
        if (first + index == types.starts.size) {
            types.starts = types.starts.copyOf(types.starts.size * 2)
        }
        types.starts[first + index] = cursor
    }

    private fun rejected(reason: Rejection): Int {
        reject(reason)
        return 0
    }

    private fun put(word: Int) {

        val types = canonicalizer.types
        if (cursor == types.words.size) {
            types.words = types.words.copyOf(cursor * 2)
        }

        types.words[cursor] = word
        cursor++
    }
}
