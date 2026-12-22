package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import java.io.IOException
import java.io.InputStream

private const val SCRATCH_SIZE = 8192

internal class HostInput(
    private val stream: InputStream,
) : Readable {

    override val type: Filetype = Filetype.CHARACTER_DEVICE

    private val scratch = ByteArray(SCRATCH_SIZE)

    override fun read(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {

        val limit = minOf(vectors.byteCount, SCRATCH_SIZE.toLong()).toInt()
        val count = try {
            stream.read(scratch, 0, limit).coerceAtLeast(0)
        } catch (_: IOException) {
            return Completion(Errno.IO)
        }

        var done = 0
        for (index in 0 until vectors.count) {
            val size = minOf(vectors.length(index), count - done)
            memory.write(vectors.pointer(index), scratch, done, size)
            done += size
        }

        return Completion(count.toLong())
    }

    override fun close(): Errno {
        return Errno.SUCCESS
    }
}
