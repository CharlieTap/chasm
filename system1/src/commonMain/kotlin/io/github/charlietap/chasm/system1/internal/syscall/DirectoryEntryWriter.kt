package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.DirectoryEntryLayout
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.descriptor.DirectorySink

internal class DirectoryEntryWriter(
    private val memory: GuestMemory,
) : DirectorySink {

    private val header = ByteArray(DirectoryEntryLayout.SIZE)
    private var nextPointer = 0
    private var remaining = 0

    fun start(
        pointer: Int,
        length: Int,
    ) {
        nextPointer = pointer
        remaining = length
    }

    override fun accept(
        nextCookie: Long,
        inode: Long,
        type: Filetype,
        name: String,
    ): Boolean {

        val encoded = name.encodeToByteArray()
        putHeader(DirectoryEntryLayout.NEXT_COOKIE, nextCookie, Long.SIZE_BYTES)
        putHeader(DirectoryEntryLayout.INODE, inode, Long.SIZE_BYTES)
        putHeader(DirectoryEntryLayout.NAME_LENGTH, encoded.size.toLong(), Int.SIZE_BYTES)
        putHeader(DirectoryEntryLayout.FILETYPE, type.code.toLong(), Int.SIZE_BYTES)

        write(header)
        write(encoded)

        return remaining != 0
    }

    fun writtenSince(pointer: Int): Int {
        return nextPointer - pointer
    }

    private fun putHeader(
        offset: Int,
        value: Long,
        size: Int,
    ) {
        for (index in 0 until size) {
            header[offset + index] = (value ushr index * Byte.SIZE_BITS).toByte()
        }
    }

    private fun write(bytes: ByteArray) {

        val count = if (remaining.toUInt() < bytes.size.toUInt()) remaining else bytes.size
        memory.write(nextPointer, bytes, 0, count)

        nextPointer += count
        remaining -= count
    }
}
