package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
enum class Rejection {
    UnknownType,
    SuperTypeNotEarlier,
    TooManySuperTypes,
    SuperTypeTooDeep,
    TooManyTypes,
    TooManyParameters,
}
