package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.SeekOrigin
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.descriptor.File

internal class FakeFile(
    var content: ByteArray,
) : FakeNode,
    File {

    override val type: Filetype = Filetype.REGULAR_FILE

    override var openHandles = 0
        private set

    var modificationTime = 0L
        private set

    private var position = 0L

    fun open(): FakeFile {
        openHandles++
        return this
    }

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
        val completion = writeAt(memory, vectors, position)
        position += completion.word
        return completion
    }

    override fun readAt(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Long,
    ): Completion {

        var next = minOf(offset, content.size.toLong()).toInt()
        val start = next
        for (index in 0 until vectors.count) {
            val count = minOf(vectors.length(index), content.size - next)
            memory.write(vectors.pointer(index), content, next, count)
            next += count
        }

        return Completion((next - start).toLong())
    }

    override fun writeAt(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Long,
    ): Completion {

        var next = offset.toInt()
        content = content.copyOf(maxOf(content.size, next + vectors.byteCount.toInt()))
        for (index in 0 until vectors.count) {
            memory.read(vectors.pointer(index), content, next, vectors.length(index))
            next += vectors.length(index)
        }

        return Completion(vectors.byteCount)
    }

    override fun seek(
        offset: Long,
        origin: Int,
    ): Completion {

        val start = when (origin) {
            SeekOrigin.START -> 0
            SeekOrigin.CURRENT -> position
            else -> content.size.toLong()
        }
        position = start + offset

        return Completion(position)
    }

    override fun tell(): Completion {
        return Completion(position)
    }

    override fun sync(): Errno {
        return Errno.SUCCESS
    }

    override fun syncData(): Errno {
        return Errno.SUCCESS
    }

    override fun resize(size: Long): Errno {
        content = content.copyOf(size.toInt())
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
        return Errno.SUCCESS
    }

    override fun stat(destination: Stat): Errno {
        destination.clear()
        destination.type = type
        destination.size = content.size.toLong()
        destination.modificationTime = modificationTime
        return Errno.SUCCESS
    }

    override fun setTimes(
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        this.modificationTime = modificationTime
        return Errno.SUCCESS
    }

    override fun close(): Errno {
        openHandles--
        return Errno.SUCCESS
    }
}
