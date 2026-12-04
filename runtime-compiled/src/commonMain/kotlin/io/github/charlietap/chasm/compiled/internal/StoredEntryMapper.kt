package io.github.charlietap.chasm.compiled.internal

import java.io.EOFException
import java.io.File
import java.io.RandomAccessFile
import java.nio.Buffer
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

internal class StoredEntryMapper {

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    fun mapEntry(
        channel: FileChannel,
        name: ByteArray,
    ): ByteBuffer? {
        return try {
            entry(channel, name)
        } catch (_: Exception) {
            null
        }
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    fun mapEntry(
        archive: File,
        name: ByteArray,
    ): ByteBuffer? {
        return try {
            RandomAccessFile(archive, "r").use { file -> entry(file.channel, name) }
        } catch (_: Exception) {
            null
        }
    }

    fun mapFile(file: File): ByteBuffer? {
        return RandomAccessFile(file, "r").use { opened -> region(opened.channel, 0, opened.length()) }
    }

    private fun entry(
        channel: FileChannel,
        name: ByteArray,
    ): ByteBuffer? {

        val size = channel.size()
        val tailSize = minOf(size, MAX_END_RECORD).toInt()
        val tailStart = size - tailSize
        val tail = read(channel, tailStart, tailSize)

        var end = tailSize - END_RECORD
        while (end >= 0 && !(tail.getInt(end) == END_SIGNATURE && isEndRecord(tail, end, tailStart + end))) {
            end--
        }
        if (end < 0) {
            return null
        }

        val directorySize = u32(tail, end + 12)
        val directoryOffset = u32(tail, end + 16)
        val directory = read(channel, directoryOffset, Math.toIntExact(directorySize))

        var entry = 0
        while (entry + DIRECTORY_HEADER <= directory.limit() && directory.getInt(entry) == DIRECTORY_SIGNATURE) {
            val nameLength = u16(directory, entry + 28)
            val next = entry + DIRECTORY_HEADER + nameLength + u16(directory, entry + 30) + u16(directory, entry + 32)
            if (nameLength == name.size && matches(directory, entry + DIRECTORY_HEADER, name)) {
                return storedEntry(channel, name, directory, entry, directoryOffset)
            }
            entry = next
        }

        return null
    }

    private fun storedEntry(
        channel: FileChannel,
        name: ByteArray,
        directory: ByteBuffer,
        entry: Int,
        directoryOffset: Long,
    ): ByteBuffer? {

        val flags = u16(directory, entry + 8)
        val method = u16(directory, entry + 10)
        val compressedSize = u32(directory, entry + 20)
        val uncompressedSize = u32(directory, entry + 24)
        val headerOffset = u32(directory, entry + 42)

        if (flags and ENCRYPTED != 0 || method != STORED || compressedSize != uncompressedSize) {
            return null
        }
        if (compressedSize == ZIP64_MARKER || headerOffset == ZIP64_MARKER) {
            return null
        }

        return localEntry(channel, name, headerOffset, compressedSize, directoryOffset)
    }

    private fun localEntry(
        channel: FileChannel,
        name: ByteArray,
        headerOffset: Long,
        size: Long,
        directoryOffset: Long,
    ): ByteBuffer? {

        if (headerOffset + LOCAL_HEADER + name.size > directoryOffset) {
            return null
        }

        val header = read(channel, headerOffset, LOCAL_HEADER + name.size)
        val flags = u16(header, 6)
        val consistent = header.getInt(0) == LOCAL_SIGNATURE &&
            flags and ENCRYPTED == 0 &&
            u16(header, 8) == STORED &&
            u16(header, 26) == name.size &&
            matches(header, LOCAL_HEADER, name) &&
            (flags and DATA_DESCRIPTOR != 0 || u32(header, 18) == size && u32(header, 22) == size)
        if (!consistent) {
            return null
        }

        val start = headerOffset + LOCAL_HEADER + name.size + u16(header, 28)
        if (start + size > directoryOffset) {
            return null
        }

        return region(channel, start, size)
    }

    private fun isEndRecord(
        tail: ByteBuffer,
        end: Int,
        position: Long,
    ): Boolean {
        return end + END_RECORD + u16(tail, end + 20) == tail.limit() &&
            u16(tail, end + 4) == 0 &&
            u16(tail, end + 6) == 0 &&
            u16(tail, end + 8) == u16(tail, end + 10) &&
            u32(tail, end + 16) + u32(tail, end + 12) == position
    }

    private fun region(
        channel: FileChannel,
        position: Long,
        size: Long,
    ): ByteBuffer? {
        return if (size > Int.MAX_VALUE) null else channel.map(FileChannel.MapMode.READ_ONLY, position, size)
    }

    private fun matches(
        buffer: ByteBuffer,
        at: Int,
        bytes: ByteArray,
    ): Boolean {
        return bytes.indices.all { index -> buffer.get(at + index) == bytes[index] }
    }

    private fun u16(
        buffer: ByteBuffer,
        at: Int,
    ): Int {
        return buffer.getShort(at).toInt() and 0xFFFF
    }

    private fun u32(
        buffer: ByteBuffer,
        at: Int,
    ): Long {
        return buffer.getInt(at).toLong() and 0xFFFFFFFFL
    }

    private fun read(
        channel: FileChannel,
        position: Long,
        size: Int,
    ): ByteBuffer {

        val buffer = ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
        while (buffer.hasRemaining()) {
            if (channel.read(buffer, position + buffer.position()) < 0) {
                throw EOFException("zip ends early")
            }
        }

        val flipped: Buffer = buffer
        flipped.flip()

        return buffer
    }

    private companion object {
        const val STORED = 0
        const val ENCRYPTED = 0x1
        const val DATA_DESCRIPTOR = 0x8
        const val END_SIGNATURE = 0x06054b50
        const val DIRECTORY_SIGNATURE = 0x02014b50
        const val LOCAL_SIGNATURE = 0x04034b50
        const val END_RECORD = 22
        const val DIRECTORY_HEADER = 46
        const val LOCAL_HEADER = 30
        const val ZIP64_MARKER = 0xFFFFFFFFL
        const val MAX_END_RECORD = 22L + 0xFFFF
    }
}
