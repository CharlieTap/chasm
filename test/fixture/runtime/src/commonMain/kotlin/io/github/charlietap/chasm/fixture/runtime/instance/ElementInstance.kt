package io.github.charlietap.chasm.fixture.runtime.instance

import io.github.charlietap.chasm.fixture.type.table.referenceTypeWord
import io.github.charlietap.chasm.runtime.instance.ElementInstance
import io.github.charlietap.chasm.type.table.TypeWord

fun elementInstance(
    type: TypeWord = referenceTypeWord(),
    elements: LongArray = longArrayOf(),
) = ElementInstance(
    type = type,
    elements = elements,
)
