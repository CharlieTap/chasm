package io.github.charlietap.chasm.runtime.ext

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.runtime.encoder.RV_NULL
import io.github.charlietap.chasm.type.table.TypeWord

@InternalChasmApi
val TypeWord.defaultBits: Long
    get() = if (isReference && isNullable) RV_NULL else 0L
