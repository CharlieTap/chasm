package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class RecursiveTypeWriter internal constructor(
    private val canonicalizer: TypeCanonicalizer,
) {

    internal var subTypeCount = 0
        private set
    internal var cursor = 0
        private set
    internal var rejection: Rejection? = null
        private set

    private var index = 0
    private var depths = IntArray(16)

    val firstId: Int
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

    inline fun subType(
        kind: CompositeKind,
        final: Boolean,
        superType: Int,
        write: RecursiveTypeWriter.() -> Unit,
    ) {
        beginSubType(kind, final, superType)
        write()
        endSubType()
    }

    fun parameterCount(count: Int) {

        if (count > TypeWord.PAYLOAD) {
            reject(Rejection.TooManyParameters)
        }

        put(count)
    }

    fun type(word: TypeWord) {

        if (word.isUnknown) {
            reject(Rejection.UnknownType)
        }

        put(word.bits)
    }

    @PublishedApi
    internal fun beginSubType(
        kind: CompositeKind,
        final: Boolean,
        superType: Int,
    ) {

        val id = firstId + index
        val depth = when {
            superType == Types.NO_SUPER_TYPE -> 0
            superType == TypeWord.UNKNOWN_ID -> {
                reject(Rejection.UnknownType)
                0
            }
            superType >= id -> {
                reject(Rejection.SuperTypeNotEarlier)
                0
            }
            superType >= firstId -> depths[superType - firstId] + 1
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

    @PublishedApi
    internal fun endSubType() {

        index++

        val types = canonicalizer.types
        if (firstId + index == types.starts.size) {
            types.starts = types.starts.copyOf(types.starts.size * 2)
        }
        types.starts[firstId + index] = cursor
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
