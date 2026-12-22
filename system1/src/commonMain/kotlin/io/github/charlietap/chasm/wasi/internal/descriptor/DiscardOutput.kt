package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors

internal class DiscardOutput :
    Writable,
    Pollable {

    override val type: Filetype = Filetype.CHARACTER_DEVICE

    override val readyToRead: Boolean = false

    override val readyToWrite: Boolean = true

    override val readableBytes: Long = 0

    override val writableBytes: Long = Int.MAX_VALUE.toLong()

    override val hangup: Boolean = false

    override fun write(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {
        return Completion(vectors.byteCount)
    }

    override suspend fun awaitChange() {
    }

    override fun close(): Errno {
        return Errno.SUCCESS
    }
}
