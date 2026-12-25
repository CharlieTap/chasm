package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors

internal const val MIN_FILE_CAPACITY = 64

internal expect class MemoryBytes(content: ByteArray) {

    val size: Int

    fun resize(newSize: Int)

    fun readInto(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Int,
    ): Long

    fun writeFrom(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Int,
    ): Long

    fun toByteArray(): ByteArray
}
