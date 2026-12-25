package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.system1.WasiPipe
import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors

internal class PipeReader(
    private val pipe: WasiPipe,
) : Readable,
    Pollable {

    override val type: Filetype = Filetype.CHARACTER_DEVICE

    override val readyToRead: Boolean
        get() {
            return pipe.hostClosed || pipe.guestClosed || pipe.pendingBytes > 0
        }

    override val readyToWrite: Boolean = false

    override val readableBytes: Long
        get() {
            return pipe.pendingBytes
        }

    override val writableBytes: Long = 0

    override val hangup: Boolean
        get() {
            return pipe.hostClosed && pipe.pendingBytes == 0L
        }

    override fun read(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {

        if (pipe.guestClosed) {
            return Completion(Errno.BADF)
        }

        if (vectors.byteCount == 0L) {
            return Completion(0)
        }

        val closed = pipe.hostClosed
        var total = 0L
        for (index in 0 until vectors.count) {

            val pointer = vectors.pointer(index)
            val length = vectors.length(index)
            val count = pipe.takeBytes(length) { bytes, start, size, done ->
                memory.write(pointer + done, bytes, start, size)
            }

            total += count
            if (count < length) {
                break
            }
        }

        if (total == 0L && !closed) {
            return Completion(Errno.AGAIN)
        }

        return Completion(total)
    }

    override suspend fun awaitChange() {
        pipe.awaitBytes()
    }

    override fun close(): Errno {
        pipe.closeGuestEnd()
        return Errno.SUCCESS
    }
}
