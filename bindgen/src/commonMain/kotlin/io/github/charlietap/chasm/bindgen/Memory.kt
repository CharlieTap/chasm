package io.github.charlietap.chasm.bindgen

public interface Memory {

    public val pages: Int

    public val byteSize: Int

    public fun grow(pagesToAdd: Int): Int

    public fun readByte(pointer: Int): Byte

    public fun readShort(pointer: Int): Short

    public fun readInt(pointer: Int): Int

    public fun readLong(pointer: Int): Long

    public fun readFloat(pointer: Int): Float

    public fun readDouble(pointer: Int): Double

    public fun readUByte(pointer: Int): UByte

    public fun readUShort(pointer: Int): UShort

    public fun readUInt(pointer: Int): UInt

    public fun readULong(pointer: Int): ULong

    public fun readBytes(
        buffer: ByteArray,
        memoryPointer: Int,
        bytesToRead: Int,
        bufferPointer: Int = 0,
    )

    public fun readUtf8String(
        pointer: Int,
        stringLengthInBytes: Int,
    ): String

    public fun readNullTerminatedUtf8String(pointer: Int): String

    public fun writeByte(
        pointer: Int,
        value: Byte,
    )

    public fun writeShort(
        pointer: Int,
        value: Short,
    )

    public fun writeInt(
        pointer: Int,
        value: Int,
    )

    public fun writeLong(
        pointer: Int,
        value: Long,
    )

    public fun writeFloat(
        pointer: Int,
        value: Float,
    )

    public fun writeDouble(
        pointer: Int,
        value: Double,
    )

    public fun writeBytes(
        pointer: Int,
        buffer: ByteArray,
        bufferPointer: Int = 0,
        bytesToWrite: Int = buffer.size - bufferPointer,
    )

    public fun writeUtf8String(
        pointer: Int,
        string: String,
    )

    public fun fill(
        pointer: Int,
        value: Byte,
        bytesToFill: Int,
    )

    public fun copy(
        sourcePointer: Int,
        destinationPointer: Int,
        bytesToCopy: Int,
        source: Memory = this,
    )

    public fun move(
        sourcePointer: Int,
        destinationPointer: Int,
        bytesToMove: Int,
        source: Memory = this,
    )
}
