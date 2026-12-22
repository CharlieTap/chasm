package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.embedding.memory.memoryByteSize
import io.github.charlietap.chasm.embedding.memory.unsafeBorrowMemoryPointer
import io.github.charlietap.chasm.embedding.shapes.Memory
import io.github.charlietap.chasm.host.UnsafeHostApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.IntVar
import kotlinx.cinterop.LongVar
import kotlinx.cinterop.ShortVar
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.convert
import kotlinx.cinterop.plus
import kotlinx.cinterop.pointed
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.cinterop.value
import platform.posix.memcpy

internal actual class GuestMemory {

    private var attached: Memory? = null
    private var attachedSize = 0

    var base: CPointer<ByteVar>? = null
        private set

    actual val size: Int
        get() {
            return attachedSize
        }

    @OptIn(UnsafeHostApi::class)
    actual fun attach(memory: Memory) {

        val byteSize = memoryByteSize(memory)
        if (memory === attached && byteSize == attachedSize) {
            return
        }

        attached = memory
        base = unsafeBorrowMemoryPointer(memory)
        attachedSize = byteSize
    }

    actual fun detach() {
        attached = null
        base = null
        attachedSize = 0
    }

    actual fun readInt(pointer: Int): Int {
        return address(pointer).reinterpret<IntVar>().pointed.value
    }

    actual fun readLong(pointer: Int): Long {
        return address(pointer).reinterpret<LongVar>().pointed.value
    }

    actual fun writeByte(
        pointer: Int,
        value: Byte,
    ) {
        address(pointer).pointed.value = value
    }

    actual fun writeShort(
        pointer: Int,
        value: Short,
    ) {
        address(pointer).reinterpret<ShortVar>().pointed.value = value
    }

    actual fun writeInt(
        pointer: Int,
        value: Int,
    ) {
        address(pointer).reinterpret<IntVar>().pointed.value = value
    }

    actual fun writeLong(
        pointer: Int,
        value: Long,
    ) {
        address(pointer).reinterpret<LongVar>().pointed.value = value
    }

    actual fun read(
        pointer: Int,
        destination: ByteArray,
        offset: Int,
        length: Int,
    ) {

        if (length == 0) {
            return
        }

        destination.usePinned { pinned ->
            memcpy(pinned.addressOf(offset), address(pointer), length.convert())
        }
    }

    actual fun write(
        pointer: Int,
        source: ByteArray,
        offset: Int,
        length: Int,
    ) {

        if (length == 0) {
            return
        }

        source.usePinned { pinned ->
            memcpy(address(pointer), pinned.addressOf(offset), length.convert())
        }
    }

    private fun address(pointer: Int): CPointer<ByteVar> {
        return (base!! + pointer.toUInt().toLong())!!
    }
}
