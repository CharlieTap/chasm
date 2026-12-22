package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.system1.internal.DescriptorEntry
import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.descriptor.Descriptor
import io.github.charlietap.chasm.wasi.internal.descriptor.Writable
import kotlin.concurrent.Volatile

internal fun descriptorEntry(
    descriptor: Descriptor = fakeStream(),
    canRead: Boolean = true,
    canWrite: Boolean = true,
    flags: Int = 0,
    readOnly: Boolean = false,
    guestPath: ByteArray? = null,
): DescriptorEntry {
    return DescriptorEntry(descriptor, canRead, canWrite, flags, readOnly, guestPath)
}

internal fun fakeStream(): FakeStream {
    return FakeStream()
}

internal class FakeStream : Writable {

    override val type: Filetype = Filetype.CHARACTER_DEVICE

    @Volatile
    var closeCount = 0
        private set

    override fun write(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {
        return Completion(vectors.byteCount)
    }

    override fun close(): Errno {
        closeCount++
        return Errno.SUCCESS
    }
}
