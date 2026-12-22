package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.embedding.memory.memoryByteSize
import io.github.charlietap.chasm.embedding.shapes.Memory
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal actual class GuestMemory {

    private var attached: Memory? = null
    private var attachedSize = 0
    private var buffer: ByteBuffer = ByteBuffer.allocate(0)
    private var cursor: ByteBuffer = buffer
    private var views: Array<ByteBuffer> = emptyArray()

    actual val size: Int
        get() {
            return attachedSize
        }

    actual fun attach(memory: Memory) {

        val byteSize = memoryByteSize(memory)
        if (memory === attached && byteSize == attachedSize) {
            return
        }

        val borrowed = borrowBuffer(memory).apply {
            order(ByteOrder.LITTLE_ENDIAN)
            clear()
            limit(byteSize)
        }

        attached = memory
        buffer = borrowed
        cursor = borrowed.duplicate()
        views = emptyArray()
        attachedSize = byteSize
    }

    actual fun detach() {
        attached = null
        attachedSize = 0
    }

    actual fun readInt(pointer: Int): Int {
        return buffer.getInt(pointer)
    }

    actual fun readLong(pointer: Int): Long {
        return buffer.getLong(pointer)
    }

    actual fun writeByte(
        pointer: Int,
        value: Byte,
    ) {
        buffer.put(pointer, value)
    }

    actual fun writeShort(
        pointer: Int,
        value: Short,
    ) {
        buffer.putShort(pointer, value)
    }

    actual fun writeInt(
        pointer: Int,
        value: Int,
    ) {
        buffer.putInt(pointer, value)
    }

    actual fun writeLong(
        pointer: Int,
        value: Long,
    ) {
        buffer.putLong(pointer, value)
    }

    actual fun read(
        pointer: Int,
        destination: ByteArray,
        offset: Int,
        length: Int,
    ) {
        cursor.position(pointer)
        cursor.get(destination, offset, length)
    }

    actual fun write(
        pointer: Int,
        source: ByteArray,
        offset: Int,
        length: Int,
    ) {
        cursor.position(pointer)
        cursor.put(source, offset, length)
    }

    fun views(vectors: IoVectors): Array<ByteBuffer> {

        if (views.size < vectors.count) {
            val capacity = maxOf(vectors.count, views.size * 2)
            views = Array(capacity) { index -> views.getOrNull(index) ?: buffer.duplicate() }
        }

        for (index in 0 until vectors.count) {
            val view = views[index]
            val start = vectors.pointer(index)
            view.limit(start + vectors.length(index))
            view.position(start)
        }

        return views
    }
}
