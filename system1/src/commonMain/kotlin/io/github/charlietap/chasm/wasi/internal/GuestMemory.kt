package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.embedding.shapes.Memory

internal expect class GuestMemory() {

    val size: Int

    fun attach(memory: Memory)

    fun detach()

    fun readInt(pointer: Int): Int

    fun readLong(pointer: Int): Long

    fun writeByte(
        pointer: Int,
        value: Byte,
    )

    fun writeShort(
        pointer: Int,
        value: Short,
    )

    fun writeInt(
        pointer: Int,
        value: Int,
    )

    fun writeLong(
        pointer: Int,
        value: Long,
    )

    fun read(
        pointer: Int,
        destination: ByteArray,
        offset: Int,
        length: Int,
    )

    fun write(
        pointer: Int,
        source: ByteArray,
        offset: Int,
        length: Int,
    )
}

internal fun GuestMemory.holds(
    pointer: Int,
    length: Int,
): Boolean {
    return pointer.toUInt().toLong() + length.toUInt().toLong() <= size
}
