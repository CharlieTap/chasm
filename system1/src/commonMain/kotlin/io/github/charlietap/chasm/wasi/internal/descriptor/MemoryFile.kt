package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.system1.WasiClock
import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.DescriptorFlags
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.SeekOrigin
import io.github.charlietap.chasm.wasi.internal.Stat

internal class MemoryFile(
    val tree: MemoryTree,
    private val node: FileNode,
    descriptorFlags: Int,
    private val clock: WasiClock,
) : File {

    override val type = Filetype.REGULAR_FILE

    private var position = 0L
    private var appends = descriptorFlags and DescriptorFlags.APPEND != 0

    override fun read(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {

        val completion = readAt(memory, vectors, position)
        position += completion.word

        return completion
    }

    override fun write(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {

        val start = if (appends) node.size else position
        val completion = writeAt(memory, vectors, start)
        if (!completion.failed && completion.word > 0) {
            position = start + completion.word
        }

        return completion
    }

    override fun readAt(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Long,
    ): Completion {
        return if (offset >= node.size) {
            Completion(0)
        } else {
            Completion(node.bytes.readInto(memory, vectors, offset.toInt()))
        }
    }

    override fun writeAt(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Long,
    ): Completion {

        if (vectors.byteCount == 0L) {
            return Completion(0)
        }
        if (offset > Int.MAX_VALUE - vectors.byteCount) {
            return Completion(Errno.FBIG)
        }

        val count = node.bytes.writeFrom(memory, vectors, offset.toInt())
        node.markWritten(clock.nanoseconds())

        return Completion(count)
    }

    override fun seek(
        offset: Long,
        origin: Int,
    ): Completion {

        val base = when (origin) {
            SeekOrigin.START -> 0
            SeekOrigin.CURRENT -> position
            else -> node.size
        }
        val target = base + offset
        if (target < 0) {
            return Completion(if (offset < 0) Errno.INVAL else Errno.OVERFLOW)
        }

        position = target

        return Completion(target)
    }

    override fun tell(): Completion {
        return Completion(position)
    }

    override fun sync(): Errno {
        return tree.sync()
    }

    override fun syncData(): Errno {
        return tree.sync()
    }

    override fun resize(size: Long): Errno {

        if (size > Int.MAX_VALUE) {
            return Errno.FBIG
        }

        node.bytes.resize(size.toInt())
        node.markWritten(clock.nanoseconds())

        return Errno.SUCCESS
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
        node.writeStat(destination)
        return Errno.SUCCESS
    }

    override fun setTimes(
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        node.setTimes(accessTime, modificationTime, timestampFlags, clock.nanoseconds())
        return Errno.SUCCESS
    }

    override fun close(): Errno {
        return Errno.SUCCESS
    }
}
