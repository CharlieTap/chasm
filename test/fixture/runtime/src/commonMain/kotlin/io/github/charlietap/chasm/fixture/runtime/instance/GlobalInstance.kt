package io.github.charlietap.chasm.fixture.runtime.instance

import io.github.charlietap.chasm.fixture.type.table.typeWord
import io.github.charlietap.chasm.runtime.instance.GlobalInstance
import io.github.charlietap.chasm.type.table.TypeWord

fun globalInstance(
    type: TypeWord = typeWord(),
    value: Long = 0L,
) = GlobalInstance(
    type = type,
    value = value,
)
