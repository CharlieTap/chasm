package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.Uint8Array
import io.github.charlietap.chasm.wasi.internal.toByteArray
import io.github.charlietap.chasm.wasi.internal.toUint8Array

internal actual class MemoryBytes actual constructor(content: ByteArray) {

    private var bytes = content.toUint8Array()
    private var length = content.size

    actual val size: Int
        get() {
            return length
        }

    actual fun resize(newSize: Int) {

        if (newSize > bytes.length) {
            val grown = Uint8Array(maxOf(newSize, bytes.length * 2, MIN_FILE_CAPACITY))
            grown.set(bytes, 0)
            bytes = grown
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
                memory.bytes.set(bytes.subarray(position, position + count), vectors.pointer(index))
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
            val pointer = vectors.pointer(index)
            val count = vectors.length(index)
            if (count > 0) {
                bytes.set(memory.bytes.subarray(pointer, pointer + count), position)
                position += count
            }
        }

        return vectors.byteCount
    }

    fun adopt(stored: Uint8Array) {
        bytes = stored
        length = stored.length
    }

    fun view(): Uint8Array {
        return bytes.subarray(0, length)
    }

    actual fun toByteArray(): ByteArray {
        return bytes.toByteArray(size)
    }
}
