package io.github.charlietap.chasm.compiled.format

import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class TableInput(
    private val bytes: ByteArray,
    offset: Int,
    length: Int,
) {

    private val buffer = ByteBuffer.wrap(bytes, offset, length).order(ByteOrder.LITTLE_ENDIAN)

    fun byte(): Int {

        need(Byte.SIZE_BYTES)

        return buffer.get().toInt() and 0xFF
    }

    fun int(): Int {

        need(Int.SIZE_BYTES)

        return buffer.getInt()
    }

    fun long(): Long {

        need(Long.SIZE_BYTES)

        return buffer.getLong()
    }

    fun ints(): IntArray {
        return IntArray(count(Int.SIZE_BYTES)) { int() }
    }

    fun flag(): Boolean {
        return when (val value = byte()) {
            0 -> false
            1 -> true
            else -> throw MalformedModuleTableException("a flag holds $value")
        }
    }

    fun ordinal(size: Int): Int {

        val value = byte()
        if (value >= size) {
            throw MalformedModuleTableException("an ordinal of $value is outside its $size values")
        }

        return value
    }

    fun count(entryBytes: Int): Int {
        return checkedCount(int(), entryBytes)
    }

    fun optionalCount(entryBytes: Int): Int? {

        val count = int()
        if (count == NO_COUNT) {
            return null
        }

        return checkedCount(count, entryBytes)
    }

    fun skipText() {

        val length = count(Byte.SIZE_BYTES)
        val positioned: Buffer = buffer
        positioned.position(buffer.position() + length)
    }

    fun text(): String {

        val length = count(Byte.SIZE_BYTES)
        val start = buffer.position()
        val positioned: Buffer = buffer
        positioned.position(start + length)

        return String(bytes, start, length, Charsets.UTF_8)
    }

    private fun checkedCount(
        count: Int,
        entryBytes: Int,
    ): Int {

        if (count < 0 || count.toLong() * entryBytes > buffer.remaining()) {
            throw MalformedModuleTableException("a count of $count does not fit its section")
        }

        return count
    }

    private fun need(count: Int) {
        if (buffer.remaining() < count) {
            throw MalformedModuleTableException("a section ends early")
        }
    }
}
