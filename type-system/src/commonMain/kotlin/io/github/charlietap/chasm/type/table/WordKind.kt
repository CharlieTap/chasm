package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
enum class WordKind {
    Bottom,
    Number,
    Vector,
    Packed,
    AbstractReference,
    ConcreteReference,
}
