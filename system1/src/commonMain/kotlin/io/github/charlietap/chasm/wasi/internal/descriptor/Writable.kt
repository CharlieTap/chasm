package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors

internal interface Writable : Descriptor {

    fun write(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion
}
