package io.github.charlietap.chasm.fixture.type.table

import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.chasm.type.table.CanonicalResultType
import io.github.charlietap.chasm.type.table.TypeWord

fun canonicalResultType(words: List<TypeWord> = emptyList()): CanonicalResultType {
    return CanonicalResultType(IntArray(words.size) { index -> words[index].bits })
}

fun canonicalFunctionType(
    parameters: List<TypeWord> = emptyList(),
    results: List<TypeWord> = emptyList(),
) = CanonicalFunctionType(
    parameters = canonicalResultType(parameters),
    results = canonicalResultType(results),
)
