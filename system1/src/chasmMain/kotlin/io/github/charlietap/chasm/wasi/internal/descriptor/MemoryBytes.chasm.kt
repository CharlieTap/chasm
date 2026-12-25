package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors

internal actual class MemoryBytes actual constructor(content: ByteArray) {

    private var bytes = content.copyOf()
    private var length = content.size

    actual val size: Int
        get() {
            return length
        }

    actual fun resize(newSize: Int) {

        if (newSize > bytes.size) {
            bytes = bytes.copyOf(maxOf(newSize, bytes.size * 2, MIN_FILE_CAPACITY))
        } else if (newSize < length) {
            bytes.fill(0, newSize, length)
        }

        length = newSize
    }

    actual fun readInto(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Int,
    ): Long {

        var position = offset
        for (index in 0 until vectors.count) {
            val count = minOf(vectors.length(index), size - position)
            if (count > 0) {
                memory.write(vectors.pointer(index), bytes, position, count)
                position += count
            }
        }

        return (position - offset).toLong()
    }

    actual fun writeFrom(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Int,
    ): Long {

        resize(maxOf(size, offset + vectors.byteCount.toInt()))

        var position = offset
        for (index in 0 until vectors.count) {
            val count = vectors.length(index)
            if (count > 0) {
                memory.read(vectors.pointer(index), bytes, position, count)
                position += count
            }
        }

        return vectors.byteCount
    }

    actual fun toByteArray(): ByteArray {
        return bytes.copyOf(size)
    }
}
