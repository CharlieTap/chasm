package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.SeekOrigin
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.errnoOf
import io.github.charlietap.chasm.wasi.internal.host.s1_advise
import io.github.charlietap.chasm.wasi.internal.host.s1_close
import io.github.charlietap.chasm.wasi.internal.host.s1_datasync
import io.github.charlietap.chasm.wasi.internal.host.s1_preadv
import io.github.charlietap.chasm.wasi.internal.host.s1_pwritev
import io.github.charlietap.chasm.wasi.internal.host.s1_readv
import io.github.charlietap.chasm.wasi.internal.host.s1_resize
import io.github.charlietap.chasm.wasi.internal.host.s1_seek
import io.github.charlietap.chasm.wasi.internal.host.s1_set_flags
import io.github.charlietap.chasm.wasi.internal.host.s1_set_times
import io.github.charlietap.chasm.wasi.internal.host.s1_stat
import io.github.charlietap.chasm.wasi.internal.host.s1_sync
import io.github.charlietap.chasm.wasi.internal.host.s1_writev
import io.github.charlietap.chasm.wasi.internal.readFrom

internal class PosixFile(
    private val handle: Int,
    override val type: Filetype,
) : File {

    override fun read(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {
        return Completion(s1_readv(handle, memory.base, vectors.arrayPointer.toUInt(), vectors.count))
    }

    override fun write(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {
        return Completion(s1_writev(handle, memory.base, vectors.arrayPointer.toUInt(), vectors.count))
    }

    override fun readAt(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Long,
    ): Completion {
        return Completion(s1_preadv(handle, memory.base, vectors.arrayPointer.toUInt(), vectors.count, offset))
    }

    override fun writeAt(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Long,
    ): Completion {
        return Completion(s1_pwritev(handle, memory.base, vectors.arrayPointer.toUInt(), vectors.count, offset))
    }

    override fun seek(
        offset: Long,
        origin: Int,
    ): Completion {
        return Completion(s1_seek(handle, offset, origin))
    }

    override fun tell(): Completion {
        return seek(0, SeekOrigin.CURRENT)
    }

    override fun sync(): Errno {
        return errnoOf(s1_sync(handle))
    }

    override fun syncData(): Errno {
        return errnoOf(s1_datasync(handle))
    }

    override fun resize(size: Long): Errno {
        return errnoOf(s1_resize(handle, size))
    }

    override fun advise(
        offset: Long,
        length: Long,
        advice: Int,
    ): Errno {
        return errnoOf(s1_advise(handle, offset, length, advice))
    }

    override fun setFlags(flags: Int): Errno {
        return errnoOf(s1_set_flags(handle, flags))
    }

    override fun stat(destination: Stat): Errno {
        return destination.readFrom { status -> s1_stat(handle, status) }
    }

    override fun setTimes(
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        return errnoOf(s1_set_times(handle, accessTime, modificationTime, timestampFlags))
    }

    override fun close(): Errno {
        return errnoOf(s1_close(handle))
    }
}
