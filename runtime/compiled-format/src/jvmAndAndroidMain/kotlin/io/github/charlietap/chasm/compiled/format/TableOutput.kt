package io.github.charlietap.chasm.compiled.format

internal class TableOutput {

    private var bytes = ByteArray(INITIAL_CAPACITY)

    var size: Int = 0
        private set

    fun byte(value: Int) {
        reserve(1)
        bytes[size++] = value.toByte()
    }

    fun int(value: Int) {
        reserve(Int.SIZE_BYTES)
        setInt(size, value)
        size += Int.SIZE_BYTES
    }

    fun long(value: Long) {
        reserve(Long.SIZE_BYTES)
        setLong(size, value)
        size += Long.SIZE_BYTES
    }

    fun ints(values: IntArray) {
        int(values.size)
        values.forEach { value -> int(value) }
    }

    fun text(value: String) {

        val encoded = value.encodeToByteArray()

        int(encoded.size)
        append(encoded)
    }

    fun append(value: ByteArray) {
        reserve(value.size)
        value.copyInto(bytes, size)
        size += value.size
    }

    fun setInt(
        at: Int,
        value: Int,
    ) {
        bytes[at] = value.toByte()
        bytes[at + 1] = (value ushr 8).toByte()
        bytes[at + 2] = (value ushr 16).toByte()
        bytes[at + 3] = (value ushr 24).toByte()
    }

    fun setLong(
        at: Int,
        value: Long,
    ) {
        setInt(at, value.toInt())
        setInt(at + Int.SIZE_BYTES, (value ushr Int.SIZE_BITS).toInt())
    }

    fun toByteArray(): ByteArray {
        return bytes.copyOf(size)
    }

    private fun reserve(count: Int) {
        if (size + count > bytes.size) {
            bytes = bytes.copyOf(maxOf(bytes.size * 2, size + count))
        }
    }

    private companion object {
        const val INITIAL_CAPACITY = 4096
    }
}
