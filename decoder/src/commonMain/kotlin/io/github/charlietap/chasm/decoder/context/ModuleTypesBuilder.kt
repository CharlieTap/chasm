package io.github.charlietap.chasm.decoder.context

import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.InvalidType
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.RecursiveTypeWriter
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types

internal class ModuleTypesBuilder(
    val canonicalizer: TypeCanonicalizer = TypeCanonicalizer(),
) {

    var count = 0
        private set

    private var ids = IntArray(16)
    private var recursiveTypeStart = 0
    private var recursiveTypeEnd = 0
    private var invalid: InvalidType? = null

    fun id(typeIndex: Int): Int {
        return when {
            typeIndex < 0 || typeIndex >= recursiveTypeEnd -> TypeWord.UNKNOWN_ID
            typeIndex >= recursiveTypeStart -> canonicalizer.types.size + typeIndex - recursiveTypeStart
            else -> ids[typeIndex]
        }
    }

    fun canBeFunctionType(typeIndex: Int): Boolean {
        val id = id(typeIndex)
        return if (id == TypeWord.UNKNOWN_ID) {
            typeIndex in 0 until count
        } else {
            canonicalizer.types.compositeKind(id) == CompositeKind.Function
        }
    }

    inline fun recursiveType(
        subTypeCount: Int,
        write: RecursiveTypeWriter.() -> Unit,
    ): Int {

        beginRecursiveType(subTypeCount)
        val id = canonicalizer.recursiveType(subTypeCount, write)
        endRecursiveType(id)

        return id
    }

    private fun beginRecursiveType(subTypeCount: Int) {
        recursiveTypeStart = count
        recursiveTypeEnd = count + subTypeCount
    }

    private fun endRecursiveType(id: Int) {

        val rejection = canonicalizer.rejection
        if (rejection != null && invalid == null) {
            invalid = InvalidType(recursiveTypeStart, rejection)
        }

        for (offset in 0 until recursiveTypeEnd - recursiveTypeStart) {
            add(if (id == Types.NO_TYPE) TypeWord.UNKNOWN_ID else id + offset)
        }
        recursiveTypeStart = count
    }

    fun declare(id: Int) {
        add(id)
        recursiveTypeStart = count
        recursiveTypeEnd = count
    }

    fun build(): ModuleTypes {
        return ModuleTypes(canonicalizer.types, ids.copyOf(count), invalid)
    }

    private fun add(id: Int) {

        if (count == ids.size) {
            ids = ids.copyOf(count * 2)
        }

        ids[count] = id
        count++
    }
}
