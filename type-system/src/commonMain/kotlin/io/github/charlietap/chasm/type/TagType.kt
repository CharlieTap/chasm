package io.github.charlietap.chasm.type

import io.github.charlietap.chasm.type.ext.asFunctionType

data class TagType(
    val attribute: Attribute,
    val type: DefinedType,
) {
    val functionType: FunctionType
        get() = type.subType.compositeType.asFunctionType()

    sealed interface Attribute {
        data object Exception : Attribute
    }
}
