package io.github.charlietap.chasm.ast.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.TagType

@InternalChasmApi
data class ModuleTagType(
    val attribute: TagType.Attribute,
    val typeIndex: Index.TypeIndex,
)
