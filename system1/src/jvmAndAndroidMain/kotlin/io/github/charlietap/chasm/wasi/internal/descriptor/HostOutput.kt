package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import java.io.PrintStream

private const val SCRATCH_SIZE = 8192

internal class HostOutput(
    private val stream: PrintStream,
) : Writable {

    override val type: Filetype = Filetype.CHARACTER_DEVICE

    private val scratch = ByteArray(SCRATCH_SIZE)

    override fun write(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {

        for (index in 0 until vectors.count) {

            val pointer = vectors.pointer(index)
            val length = vectors.length(index)
            var done = 0
            while (done < length) {
                val size = minOf(length - done, SCRATCH_SIZE)
                memory.read(pointer + done, scratch, 0, size)
                stream.write(scratch, 0, size)
                done += size
            }
        }

        return if (stream.checkError()) Completion(Errno.PIPE) else Completion(vectors.byteCount)
    }

    override fun close(): Errno {
        return Errno.SUCCESS
    }
}
