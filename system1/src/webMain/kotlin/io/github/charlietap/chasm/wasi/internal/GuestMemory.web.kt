package io.github.charlietap.chasm.wasi.internal

private val absent = CallerMemory()

internal actual class GuestMemory {

    var bytes = absent.bytes
        private set

    private var view = absent.view
    private var words = absent.words
    private var length = 0

    actual val size: Int
        get() {
            return length
        }

    actual fun attach(memory: CallerMemory) {
        view = memory.view
        bytes = memory.bytes
        words = memory.words
        length = memory.size
    }

    actual fun detach() {
        attach(absent)
    }

    actual fun readInt(pointer: Int): Int {
        return view.getInt32(pointer, true)
    }

    actual fun readLong(pointer: Int): Long {

        val low = view.getInt32(pointer, true)
        val high = view.getInt32(pointer + Int.SIZE_BYTES, true)

        return (low.toLong() and 0xFFFFFFFFL) or (high.toLong() shl Int.SIZE_BITS)
    }

    actual fun writeByte(
        pointer: Int,
        value: Byte,
    ) {
        view.setInt8(pointer, value)
    }

    actual fun writeShort(
        pointer: Int,
        value: Short,
    ) {
        view.setInt16(pointer, value, true)
    }

    actual fun writeInt(
        pointer: Int,
        value: Int,
    ) {
        view.setInt32(pointer, value, true)
    }

    actual fun writeLong(
        pointer: Int,
        value: Long,
    ) {
        view.setInt32(pointer, value.toInt(), true)
        view.setInt32(pointer + Int.SIZE_BYTES, (value shr Int.SIZE_BITS).toInt(), true)
    }

    actual fun read(
        pointer: Int,
        destination: ByteArray,
        offset: Int,
        length: Int,
    ) {
        copyOut(bytes, words, view, pointer, destination, offset, length)
    }

    actual fun write(
        pointer: Int,
        source: ByteArray,
        offset: Int,
        length: Int,
    ) {
        copyIn(bytes, words, view, pointer, source, offset, length)
    }
}
