package io.github.charlietap.chasm.type

data class DefinedType(
    val recursiveType: RecursiveType,
    val recursiveTypeIndex: Int,
) {
    val subType: SubType
        get() = recursiveType.subTypes[recursiveTypeIndex]
}
