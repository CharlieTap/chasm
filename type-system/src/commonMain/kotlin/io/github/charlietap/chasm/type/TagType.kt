package io.github.charlietap.chasm.type

data class TagType(
    val attribute: Attribute,
    val typeIndex: Int,
    val functionType: FunctionType,
) {
    sealed interface Attribute {
        data object Exception : Attribute
    }
}
