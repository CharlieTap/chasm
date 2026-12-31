package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class ModuleTypes(
    val types: Types,
    private val ids: IntArray,
    val invalid: InvalidType?,
) {

    val count: Int
        get() = ids.size

    fun id(typeIndex: Int): Int {
        return if (typeIndex in ids.indices) ids[typeIndex] else TypeWord.UNKNOWN_ID
    }

    fun ids(): IntArray {
        return ids.copyOf()
    }
}
