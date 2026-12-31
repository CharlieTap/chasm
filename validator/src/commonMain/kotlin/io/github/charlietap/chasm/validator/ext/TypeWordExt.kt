package io.github.charlietap.chasm.validator.ext

import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.type.table.TypeWord

internal val TypeWord.isDefaultable: Boolean
    get() = !isReference || isNullable

internal val AddressType.word: TypeWord
    get() = when (this) {
        AddressType.I32 -> TypeWord.number(TypeWord.I32)
        AddressType.I64 -> TypeWord.number(TypeWord.I64)
    }

internal val TypeWord.nonNull: TypeWord
    get() = TypeWord(bits and TypeWord.NULLABLE.inv())

internal fun referenceDifference(
    source: TypeWord,
    destination: TypeWord,
): TypeWord {
    return if (destination.isNullable) source.nonNull else source
}
