package io.github.charlietap.chasm.validator.type

import io.github.charlietap.chasm.type.table.TypeWord

internal data class LocalType(
    var status: InitializationStatus,
    val type: TypeWord,
)
