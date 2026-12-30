package io.github.charlietap.chasm.type.rolling

import io.github.charlietap.chasm.type.RecursiveType
import io.github.charlietap.chasm.type.rolling.substitution.RecursiveTypeSubstitutor
import io.github.charlietap.chasm.type.rolling.substitution.Substitution
import io.github.charlietap.chasm.type.rolling.substitution.TypeSubstitutor

internal typealias RecursiveTypeUnroller = (RecursiveType) -> RecursiveType

internal fun RecursiveTypeUnroller(
    recursiveType: RecursiveType,
): RecursiveType =
    RecursiveTypeUnroller(
        recursiveType = recursiveType,
        recursiveTypeSubstitutor = ::RecursiveTypeSubstitutor,
    )

internal fun RecursiveTypeUnroller(
    recursiveType: RecursiveType,
    recursiveTypeSubstitutor: TypeSubstitutor<RecursiveType>,
): RecursiveType {
    val substitution = Substitution.RecursiveTypeIndexToDefinedType(recursiveType)
    return recursiveTypeSubstitutor(recursiveType, substitution)
}
