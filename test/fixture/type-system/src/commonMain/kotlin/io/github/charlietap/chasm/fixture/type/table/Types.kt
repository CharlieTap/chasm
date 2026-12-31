package io.github.charlietap.chasm.fixture.type.table

import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.RecursiveType
import io.github.charlietap.chasm.type.table.InvalidType
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.PublicTypeCanonicalizer
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.Types

fun types(recursiveTypes: List<RecursiveType> = emptyList()): Types {
    return moduleTypes(recursiveTypes).table
}

fun moduleTypes(
    recursiveTypes: List<RecursiveType> = emptyList(),
    invalid: InvalidType? = null,
): ModuleTypes {

    val canonicalizer = TypeCanonicalizer(seed = 0)
    val publicTypeCanonicalizer = PublicTypeCanonicalizer(canonicalizer)

    val ids = recursiveTypes.flatMap { recursiveType ->
        val id = publicTypeCanonicalizer.id(DefinedType(recursiveType, 0))
        List(recursiveType.subTypes.size) { index -> id + index }
    }

    return ModuleTypes(canonicalizer.types, ids.toIntArray(), invalid)
}
