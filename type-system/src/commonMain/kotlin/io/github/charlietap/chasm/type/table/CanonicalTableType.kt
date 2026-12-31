package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.type.Limits

@InternalChasmApi
data class CanonicalTableType(
    val addressType: AddressType,
    val referenceType: TypeWord,
    val limits: Limits,
)
