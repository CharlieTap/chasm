package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors

internal class ClosedInput :
    Readable,
    Pollable {

    override val type: Filetype = Filetype.CHARACTER_DEVICE

    override val readyToRead: Boolean = true

    override val readyToWrite: Boolean = false

    override val readableBytes: Long = 0

    override val writableBytes: Long = 0

    override val hangup: Boolean = true

    override fun read(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {
        return Completion(0)
    }

    override suspend fun awaitChange() {
    }

    override fun close(): Errno {
        return Errno.SUCCESS
    }
}
