package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
data class InvalidType(
    val typeIndex: Int,
    val reason: Rejection,
)
