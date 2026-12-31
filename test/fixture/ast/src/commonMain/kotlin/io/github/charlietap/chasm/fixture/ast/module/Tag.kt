package io.github.charlietap.chasm.fixture.ast.module

import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.ModuleTagType
import io.github.charlietap.chasm.ast.module.Tag

fun tag(
    index: Index.TagIndex = tagIndex(),
    type: ModuleTagType = moduleTagType(),
) = Tag(
    index = index,
    type = type,
)
