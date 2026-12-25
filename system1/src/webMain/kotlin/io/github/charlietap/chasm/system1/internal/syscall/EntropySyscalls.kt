package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.fillWithEntropy
import io.github.charlietap.chasm.wasi.internal.holds

private const val MAX_ENTROPY_REQUEST = 65536

internal class EntropySyscalls(
    private val session: Session,
) {

    fun get(
        bufferPointer: Int,
        length: Int,
    ): Errno {

        val memory = session.memory
        if (!memory.holds(bufferPointer, length)) {
            return Errno.FAULT
        }

        var filled = 0
        while (filled < length) {
            val pointer = bufferPointer + filled
            val size = minOf(length - filled, MAX_ENTROPY_REQUEST)
            fillWithEntropy(memory.bytes.subarray(pointer, pointer + size))
            filled += size
        }

        return Errno.SUCCESS
    }
}
