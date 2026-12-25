package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.system1.WasiPipe
import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors

internal class PipeWriter(
    private val pipe: WasiPipe,
) : Writable,
    Pollable {

    override val type: Filetype = Filetype.CHARACTER_DEVICE

    override val readyToRead: Boolean = false

    override val readyToWrite: Boolean
        get() {
            return pipe.hostClosed || pipe.guestClosed || pipe.freeSpace > 0
        }

    override val readableBytes: Long = 0

    override val writableBytes: Long
        get() {
            return if (pipe.hostClosed) 0 else pipe.freeSpace
        }

    override val hangup: Boolean
        get() {
            return pipe.hostClosed
        }

    override fun write(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {

        if (pipe.guestClosed) {
            return Completion(Errno.BADF)
        }

        if (pipe.hostClosed) {
            return Completion(Errno.PIPE)
        }

        if (vectors.byteCount == 0L) {
            return Completion(0)
        }

        var total = 0L
        for (index in 0 until vectors.count) {

            val pointer = vectors.pointer(index)
            val length = vectors.length(index)
            val count = pipe.putBytes(length) { bytes, start, size, done ->
                memory.read(pointer + done, bytes, start, size)
            }

            total += count
            if (count < length) {
                break
            }
        }

        if (total == 0L) {
            return Completion(Errno.AGAIN)
        }

        return Completion(total)
    }

    override suspend fun awaitChange() {
        pipe.awaitSpace()
    }

    override fun close(): Errno {
        pipe.closeGuestEnd()
        return Errno.SUCCESS
    }
}
