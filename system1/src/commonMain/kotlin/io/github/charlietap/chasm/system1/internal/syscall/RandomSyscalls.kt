package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.holds
import kotlin.random.Random

private const val SCRATCH_SIZE = 4096

internal class RandomSyscalls(
    private val session: Session,
    private val random: Random,
) {

    private val scratch = ByteArray(SCRATCH_SIZE)

    fun get(
        bufferPointer: Int,
        length: Int,
    ): Errno {

        if (!session.memory.holds(bufferPointer, length)) {
            return Errno.FAULT
        }

        var done = 0
        while (done < length) {
            val size = minOf(length - done, SCRATCH_SIZE)
            random.nextBytes(scratch, 0, size)
            session.memory.write(bufferPointer + done, scratch, 0, size)
            done += size
        }

        return Errno.SUCCESS
    }
}
