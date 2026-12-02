package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
enum class MemoryMode {
    Helper,
    ByteArray,
    ByteBuffer,
    Unsafe,
}
