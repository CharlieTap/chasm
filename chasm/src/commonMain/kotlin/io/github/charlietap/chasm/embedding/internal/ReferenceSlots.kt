package io.github.charlietap.chasm.embedding.internal

import io.github.charlietap.chasm.type.table.CanonicalResultType
import io.github.charlietap.chasm.type.table.TypeWord

internal class ReferenceSlots(private val types: CanonicalResultType) {

    val valueCount: Int
        get() = types.size

    val valueIndices: IntArray = (0 until types.size).filter { index -> types[index].isReference }.toIntArray()

    val isEmpty: Boolean
        get() = valueIndices.isEmpty()

    fun type(index: Int): TypeWord {
        return types[index]
    }
}
