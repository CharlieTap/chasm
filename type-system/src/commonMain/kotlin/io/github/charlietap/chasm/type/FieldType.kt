package io.github.charlietap.chasm.type

data class FieldType(
    val storageType: StorageType,
    val mutability: Mutability,
) : Type
