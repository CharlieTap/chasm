package io.github.charlietap.chasm.fixture.type

import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.ext.definedType

fun tagType(
    attribute: TagType.Attribute = attribute(),
    type: DefinedType = functionType().definedType(),
) = TagType(
    attribute = attribute,
    type = type,
)
