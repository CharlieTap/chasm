package io.github.charlietap.chasm.fixture.ast.module

import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.ModuleTagType
import io.github.charlietap.chasm.fixture.type.attribute
import io.github.charlietap.chasm.type.TagType

fun moduleTagType(
    attribute: TagType.Attribute = attribute(),
    typeIndex: Index.TypeIndex = typeIndex(),
) = ModuleTagType(
    attribute = attribute,
    typeIndex = typeIndex,
)
