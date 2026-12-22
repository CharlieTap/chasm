package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.DescriptorFlags
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.SeekOrigin
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.errnoOf
import io.github.charlietap.chasm.wasi.internal.host.s1_appendv
import io.github.charlietap.chasm.wasi.internal.host.s1_close
import io.github.charlietap.chasm.wasi.internal.host.s1_position
import io.github.charlietap.chasm.wasi.internal.host.s1_preadv
import io.github.charlietap.chasm.wasi.internal.host.s1_pwritev
import io.github.charlietap.chasm.wasi.internal.host.s1_resize
import io.github.charlietap.chasm.wasi.internal.host.s1_set_times
import io.github.charlietap.chasm.wasi.internal.host.s1_stat
import io.github.charlietap.chasm.wasi.internal.host.s1_sync
import io.github.charlietap.chasm.wasi.internal.readFrom

internal class WindowsFile(
    private val handle: Int,
    override val type: Filetype,
    descriptorFlags: Int,
) : File {

    private val currentStat = Stat()
    private var appends = descriptorFlags and DescriptorFlags.APPEND != 0
    private var position = 0L

    override fun read(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {
        return advance(readAt(memory, vectors, position))
    }

    override fun write(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {

        if (appends) {
            val completion = Completion(s1_appendv(handle, memory.base, vectors.arrayPointer.toUInt(), vectors.count))
            if (completion.word > 0) {
                position = s1_position(handle)
            }
            return completion
        }

        return advance(writeAt(memory, vectors, position))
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

        val start = when (origin) {
            SeekOrigin.START -> 0
            SeekOrigin.CURRENT -> position
            else -> {
                val errno = stat(currentStat)
                if (errno != Errno.SUCCESS) {
                    return Completion(errno)
                }
                currentStat.size
            }
        }

        val target = start + offset
        if (target < 0) {
            return Completion(Errno.INVAL)
        }
        position = target

        return Completion(target)
    }

    override fun tell(): Completion {
        return Completion(position)
    }

    override fun sync(): Errno {
        return errnoOf(s1_sync(handle))
    }

    override fun syncData(): Errno {
        return sync()
    }

    override fun resize(size: Long): Errno {
        return errnoOf(s1_resize(handle, size))
    }

    override fun advise(
        offset: Long,
        length: Long,
        advice: Int,
    ): Errno {
        return Errno.SUCCESS
    }

    override fun setFlags(flags: Int): Errno {
        appends = flags and DescriptorFlags.APPEND != 0
        return Errno.SUCCESS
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

    private fun advance(completion: Completion): Completion {

        if (!completion.failed) {
            position += completion.word
        }

        return completion
    }
}
