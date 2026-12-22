package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.holds

internal class StringArraySyscalls(
    private val session: Session,
    strings: List<String>,
) {

    private val encoded = strings.map { string -> "$string\u0000".encodeToByteArray() }
    private val byteCount = encoded.sumOf { bytes -> bytes.size }

    fun sizes(
        countPointer: Int,
        byteCountPointer: Int,
    ): Errno {

        val memory = session.memory
        if (!memory.holds(countPointer, Int.SIZE_BYTES) || !memory.holds(byteCountPointer, Int.SIZE_BYTES)) {
            return Errno.FAULT
        }

        memory.writeInt(countPointer, encoded.size)
        memory.writeInt(byteCountPointer, byteCount)

        return Errno.SUCCESS
    }

    fun get(
        arrayPointer: Int,
        bufferPointer: Int,
    ): Errno {

        val memory = session.memory
        if (!memory.holds(arrayPointer, encoded.size * Int.SIZE_BYTES) || !memory.holds(bufferPointer, byteCount)) {
            return Errno.FAULT
        }

        var destination = bufferPointer
        for ((index, bytes) in encoded.withIndex()) {
            memory.writeInt(arrayPointer + index * Int.SIZE_BYTES, destination)
            memory.write(destination, bytes, 0, bytes.size)
            destination += bytes.size
        }

        return Errno.SUCCESS
    }
}
