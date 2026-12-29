package io.github.charlietap.chasm.bindgen

import kotlin.js.JsAny
import kotlin.js.js

internal expect fun copyOut(
    view: JsAny,
    pointer: Int,
    destination: ByteArray,
    offset: Int,
    length: Int,
)

internal expect fun copyIn(
    view: JsAny,
    pointer: Int,
    source: ByteArray,
    offset: Int,
    length: Int,
)

private val viewFinder: JsAny = js(
    """(function (memory, pointer, bytes) {
        var buffer = memory.buffer;
        if ((pointer >>> 0) + (bytes >>> 0) > buffer.byteLength) return null;
        if (!memory.view || memory.view.buffer !== buffer) memory.view = new DataView(buffer);
        return memory.view;
    })""",
)

private val textDecoder: JsAny = js("new TextDecoder('utf-8', { ignoreBOM: true })")

private val textEncoder: JsAny = js("new TextEncoder()")

internal class WebMemory(
    private val memory: JsAny,
) : Memory {

    override val pages: Int
        get() {
            return pageCount(memory)
        }

    override val byteSize: Int
        get() {
            return byteLength(memory)
        }

    override fun grow(pagesToAdd: Int): Int {
        return growBy(memory, pagesToAdd)
    }

    override fun readBytes(
        buffer: ByteArray,
        memoryPointer: Int,
        bytesToRead: Int,
        bufferPointer: Int,
    ) {

        checkBuffer(buffer, bufferPointer, bytesToRead)

        copyOut(view(memoryPointer, bytesToRead), memoryPointer, buffer, bufferPointer, bytesToRead)
    }

    override fun writeBytes(
        pointer: Int,
        buffer: ByteArray,
        bufferPointer: Int,
        bytesToWrite: Int,
    ) {

        checkBuffer(buffer, bufferPointer, bytesToWrite)

        copyIn(view(pointer, bytesToWrite), pointer, buffer, bufferPointer, bytesToWrite)
    }

    override fun writeUtf8String(
        pointer: Int,
        string: String,
    ) {
        if (!encodeInto(textEncoder, memory, pointer, string)) {
            throw IndexOutOfBoundsException("the string at $pointer is outside the memory")
        }
    }

    override fun fill(
        pointer: Int,
        value: Byte,
        bytesToFill: Int,
    ) {
        fillBytes(view(pointer, bytesToFill), pointer, value.toInt(), bytesToFill)
    }

    override fun copy(
        sourcePointer: Int,
        destinationPointer: Int,
        bytesToCopy: Int,
        source: Memory,
    ) {
        move(sourcePointer, destinationPointer, bytesToCopy, source)
    }

    override fun move(
        sourcePointer: Int,
        destinationPointer: Int,
        bytesToMove: Int,
        source: Memory,
    ) {

        val destinationView = view(destinationPointer, bytesToMove)
        val sourceView = (source as WebMemory).view(sourcePointer, bytesToMove)

        setBytes(destinationView, destinationPointer, sourceView, sourcePointer, bytesToMove)
    }

    override fun readUByte(pointer: Int): UByte {
        return readByte(pointer).toUByte()
    }

    override fun readUShort(pointer: Int): UShort {
        return readShort(pointer).toUShort()
    }

    override fun readUInt(pointer: Int): UInt {
        return readInt(pointer).toUInt()
    }

    override fun readULong(pointer: Int): ULong {
        return readLong(pointer).toULong()
    }

    override fun readByte(pointer: Int): Byte {
        return getInt8(view(pointer, 1), pointer).toByte()
    }

    override fun readShort(pointer: Int): Short {
        return getInt16(view(pointer, 2), pointer).toShort()
    }

    override fun readInt(pointer: Int): Int {
        return getInt32(view(pointer, 4), pointer)
    }

    override fun readLong(pointer: Int): Long {

        val view = view(pointer, 8)
        val low = getInt32(view, pointer).toLong() and 0xFFFFFFFFL
        val high = getInt32(view, pointer + 4).toLong() shl 32

        return low or high
    }

    override fun readFloat(pointer: Int): Float {
        return getFloat32(view(pointer, 4), pointer).toFloat()
    }

    override fun readDouble(pointer: Int): Double {
        return getFloat64(view(pointer, 8), pointer)
    }

    override fun readUtf8String(
        pointer: Int,
        stringLengthInBytes: Int,
    ): String {
        return decode(textDecoder, view(pointer, stringLengthInBytes), pointer, stringLengthInBytes)
    }

    override fun readNullTerminatedUtf8String(pointer: Int): String {

        val length = lengthToZero(memory, pointer)
        if (length < 0) {
            throw IndexOutOfBoundsException("the string at $pointer has no end inside the memory")
        }

        return readUtf8String(pointer, length)
    }

    override fun writeByte(
        pointer: Int,
        value: Byte,
    ) {
        setInt8(view(pointer, 1), pointer, value.toInt())
    }

    override fun writeShort(
        pointer: Int,
        value: Short,
    ) {
        setInt16(view(pointer, 2), pointer, value.toInt())
    }

    override fun writeInt(
        pointer: Int,
        value: Int,
    ) {
        setInt32(view(pointer, 4), pointer, value)
    }

    override fun writeLong(
        pointer: Int,
        value: Long,
    ) {

        val view = view(pointer, 8)
        setInt32(view, pointer, value.toInt())
        setInt32(view, pointer + 4, (value shr 32).toInt())
    }

    override fun writeFloat(
        pointer: Int,
        value: Float,
    ) {
        setFloat32(view(pointer, 4), pointer, value.toDouble())
    }

    override fun writeDouble(
        pointer: Int,
        value: Double,
    ) {
        setFloat64(view(pointer, 8), pointer, value)
    }

    private fun view(
        pointer: Int,
        bytes: Int,
    ): JsAny {
        return viewOrNull(viewFinder, memory, pointer, bytes)
            ?: throw IndexOutOfBoundsException("$bytes bytes at $pointer are outside the memory")
    }
}

private fun checkBuffer(
    buffer: ByteArray,
    pointer: Int,
    bytes: Int,
) {
    if (pointer < 0 || bytes > buffer.size - pointer) {
        throw IndexOutOfBoundsException("$bytes bytes at $pointer are outside the buffer of ${buffer.size} bytes")
    }
}

internal fun toUint8Array(bytes: ByteArray): JsAny {

    val array = newBytes(bytes.size)
    copyIn(viewOf(array), 0, bytes, 0, bytes.size)

    return array
}

private fun viewOrNull(
    finder: JsAny,
    memory: JsAny,
    pointer: Int,
    bytes: Int,
): JsAny? = js("finder(memory, pointer, bytes)")

private fun getInt8(
    view: JsAny,
    pointer: Int,
): Int = js("view.getInt8(pointer >>> 0)")

private fun getInt16(
    view: JsAny,
    pointer: Int,
): Int = js("view.getInt16(pointer >>> 0, true)")

private fun getInt32(
    view: JsAny,
    pointer: Int,
): Int = js("view.getInt32(pointer >>> 0, true)")

private fun getFloat32(
    view: JsAny,
    pointer: Int,
): Double = js("view.getFloat32(pointer >>> 0, true)")

private fun getFloat64(
    view: JsAny,
    pointer: Int,
): Double = js("view.getFloat64(pointer >>> 0, true)")

private fun setInt8(
    view: JsAny,
    pointer: Int,
    value: Int,
): Unit = js("{ view.setInt8(pointer >>> 0, value); }")

private fun setInt16(
    view: JsAny,
    pointer: Int,
    value: Int,
): Unit = js("{ view.setInt16(pointer >>> 0, value, true); }")

private fun setInt32(
    view: JsAny,
    pointer: Int,
    value: Int,
): Unit = js("{ view.setInt32(pointer >>> 0, value, true); }")

private fun setFloat32(
    view: JsAny,
    pointer: Int,
    value: Double,
): Unit = js("{ view.setFloat32(pointer >>> 0, value, true); }")

private fun setFloat64(
    view: JsAny,
    pointer: Int,
    value: Double,
): Unit = js("{ view.setFloat64(pointer >>> 0, value, true); }")

private fun decode(
    decoder: JsAny,
    view: JsAny,
    pointer: Int,
    bytes: Int,
): String =
    js("decoder.decode(new Uint8Array(view.buffer, pointer >>> 0, bytes))")

private fun newBytes(size: Int): JsAny = js("new Uint8Array(size)")

private fun viewOf(bytes: JsAny): JsAny = js("new DataView(bytes.buffer)")

private fun byteLength(memory: JsAny): Int = js("memory.buffer.byteLength | 0")

private fun pageCount(memory: JsAny): Int = js("memory.buffer.byteLength / 65536")

private fun growBy(
    memory: JsAny,
    pages: Int,
): Int = js(
    """(function () {
        try {
            return memory.grow(pages);
        } catch (failure) {
            return -1;
        }
    })()""",
)

private fun encodeInto(
    encoder: JsAny,
    memory: JsAny,
    pointer: Int,
    string: String,
): Boolean = js(
    """(function () {
        var bytes = encoder.encode(string);
        var buffer = memory.buffer;
        if ((pointer >>> 0) + bytes.length > buffer.byteLength) return false;
        new Uint8Array(buffer).set(bytes, pointer >>> 0);
        return true;
    })()""",
)

private fun lengthToZero(
    memory: JsAny,
    pointer: Int,
): Int = js(
    """(function () {
        var start = pointer >>> 0;
        var end = new Uint8Array(memory.buffer).indexOf(0, start);
        return end < 0 ? -1 : end - start;
    })()""",
)

private fun fillBytes(
    view: JsAny,
    pointer: Int,
    value: Int,
    bytes: Int,
): Unit =
    js("{ new Uint8Array(view.buffer).fill(value, pointer >>> 0, (pointer >>> 0) + bytes); }")

private fun setBytes(
    destination: JsAny,
    destinationPointer: Int,
    source: JsAny,
    sourcePointer: Int,
    bytes: Int,
): Unit =
    js("{ new Uint8Array(destination.buffer).set(new Uint8Array(source.buffer, sourcePointer >>> 0, bytes), destinationPointer >>> 0); }")
