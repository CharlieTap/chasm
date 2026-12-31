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

    override fun equals(other: Any?): Boolean {
        return this === other || other is ModuleTypes &&
            ids.contentEquals(other.ids) &&
            invalid == other.invalid &&
            types == other.types
    }

    override fun hashCode(): Int {

        var hash = ids.contentHashCode()
        hash = 31 * hash + invalid.hashCode()
        hash = 31 * hash + types.hashCode()

        return hash
    }

    @InternalChasmApi
    companion object {
        val Empty = ModuleTypes(Types(), IntArray(0), null)
    }
}
