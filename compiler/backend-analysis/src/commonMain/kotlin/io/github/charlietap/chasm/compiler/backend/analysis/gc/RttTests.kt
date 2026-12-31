package io.github.charlietap.chasm.compiler.backend.analysis.gc

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_ARRAY
import io.github.charlietap.chasm.compiler.backend.abi.COMPILED_STRUCT
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.ModuleTypes

@InternalChasmApi
data class RttTest(
    val baseClass: String,
    val depth: Int,
    val final: Boolean,
)

@InternalChasmApi
class RttTests(
    private val moduleTypes: ModuleTypes,
) {

    fun test(typeIndex: Int): RttTest {

        val types = moduleTypes.types
        val id = moduleTypes.id(typeIndex)
        val baseClass = if (types.compositeKind(id) == CompositeKind.Array) COMPILED_ARRAY else COMPILED_STRUCT

        return RttTest(baseClass, types.depth(id), types.isFinal(id))
    }
}
