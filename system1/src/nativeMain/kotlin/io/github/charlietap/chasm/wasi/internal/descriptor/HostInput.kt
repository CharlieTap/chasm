package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.host.s1_read_stream

internal class HostInput(
    private val handle: Int,
) : Readable {

    override val type: Filetype = Filetype.CHARACTER_DEVICE

    override fun read(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {
        return Completion(s1_read_stream(handle, memory.base, vectors.arrayPointer.toUInt(), vectors.count))
    }

    override fun close(): Errno {
        return Errno.SUCCESS
    }
}
