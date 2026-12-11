package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites
import java.io.ByteArrayOutputStream
import java.util.zip.CRC32

@InternalChasmApi
class TrapSitesStamper {

    fun stamp(bytes: ByteArray): Long {
        val crc = CRC32().apply { update(bytes) }.value
        return (bytes.size.toLong() shl 32) or crc
    }
}

@InternalChasmApi
class TrapSitesEncoder {

    fun encode(
        firstDefinedFunction: Int,
        functions: List<FunctionTrapSites>,
    ): ByteArray {

        val writer = GrowableByteWriter()
        writer.writeInt(MAGIC)
        writer.writeInt(firstDefinedFunction)
        writer.writeInt(functions.size)

        val directory = writer.size
        repeat(functions.size + 1) { writer.writeInt(0) }
        val recordsStart = writer.size

        functions.forEachIndexed { definedFunction, sites ->
            if (sites.size != 0 || sites.chunkStarts.isNotEmpty()) {
                writeRecord(writer, sites)
            }
            writer.patchInt(directory + RECORD_OFFSET_BYTES * (definedFunction + 1), writer.size - recordsStart)
        }

        return writer.toByteArray()
    }

    private fun writeRecord(
        writer: GrowableByteWriter,
        sites: FunctionTrapSites,
    ) {

        writer.writeUnsigned(sites.chunkStarts.size)
        var previousChunkStart = 0
        sites.chunkStarts.forEach { chunkStart ->
            writer.writeUnsigned(chunkStart - previousChunkStart)
            previousChunkStart = chunkStart
        }

        writer.writeUnsigned(sites.size)
        var previousOffset = 0
        for (site in 0 until sites.size) {
            val offset = sites.offset(site) + 1
            writer.writeSigned(offset - previousOffset)
            previousOffset = offset
        }

        writer.writeUnsigned((0 until sites.size).count { site -> sites.packedMemories(site) != 0 })
        var previousMemorySite = 0
        for (site in 0 until sites.size) {
            val packed = sites.packedMemories(site)
            if (packed != 0) {
                writer.writeUnsigned(site - previousMemorySite)
                writer.writeUnsigned(packed)
                previousMemorySite = site
            }
        }

        writer.writeUnsigned(sites.accessSites.size)
        var previousAccessSite = 0
        sites.accessSites.forEachIndexed { accessIndex, site ->
            writer.writeUnsigned(site - previousAccessSite)
            writer.writeUnsignedLong(sites.accesses[accessIndex])
            previousAccessSite = site
        }
    }
}

@InternalChasmApi
class TrapSites internal constructor(
    private val bytes: ByteArray,
    private val firstDefinedFunction: Int,
    private val functionCount: Int,
) {

    private val decodedFunctions = HashMap<Int, FunctionTrapSites>()

    private val recordsStart = TRAP_SITES_HEADER_BYTES + RECORD_OFFSET_BYTES * (functionCount + 1)

    @Synchronized
    fun function(index: Int): FunctionTrapSites? {

        val definedFunction = index - firstDefinedFunction
        if (definedFunction !in 0 until functionCount) {
            return null
        }

        return decodedFunctions.getOrPut(index) { decodeRecord(definedFunction) }
    }

    private fun decodeRecord(definedFunction: Int): FunctionTrapSites {

        val start = recordsStart + bytes.intAt(TRAP_SITES_HEADER_BYTES + RECORD_OFFSET_BYTES * definedFunction)
        val end = recordsStart + bytes.intAt(TRAP_SITES_HEADER_BYTES + RECORD_OFFSET_BYTES * (definedFunction + 1))
        if (start == end) {
            return FunctionTrapSites.EMPTY
        }

        val reader = Reader(bytes, start, end)

        var chunkStart = 0
        val chunkStarts = IntArray(reader.count()) {
            chunkStart += reader.unsigned()
            chunkStart
        }

        var offset = 0
        val offsets = IntArray(reader.count()) {
            offset += reader.signed()
            offset - 1
        }

        val memoryCount = reader.count()
        val memories = if (memoryCount == 0) IntArray(0) else IntArray(offsets.size)
        var memorySite = 0
        repeat(memoryCount) {
            memorySite += reader.unsigned()
            memories[memorySite] = reader.unsigned()
        }

        val accessCount = reader.count()
        val accessSites = IntArray(accessCount)
        val accesses = LongArray(accessCount)
        var accessSite = 0
        for (accessIndex in 0 until accessCount) {
            accessSite += reader.unsigned()
            accessSites[accessIndex] = accessSite
            accesses[accessIndex] = reader.unsignedLong()
        }

        check(reader.finished()) {
            "the trap site record of function ${firstDefinedFunction + definedFunction} has trailing bytes"
        }

        return FunctionTrapSites(chunkStarts, offsets, memories, accessSites, accesses)
    }
}

@InternalChasmApi
class TrapSitesOpener {

    fun open(bytes: ByteArray): TrapSites? {

        if (bytes.size < TRAP_SITES_HEADER_BYTES || bytes.intAt(0) != MAGIC) {
            return null
        }

        val functionCount = bytes.intAt(FUNCTION_COUNT_OFFSET).toLong() and UNSIGNED_INT_MASK
        val recordsStart = TRAP_SITES_HEADER_BYTES + RECORD_OFFSET_BYTES * (functionCount + 1)
        if (recordsStart > bytes.size || bytes.intAt(TRAP_SITES_HEADER_BYTES) != 0) {
            return null
        }

        var previousRecordOffset = 0L
        for (definedFunction in 1..functionCount.toInt()) {
            val directoryEntry = TRAP_SITES_HEADER_BYTES + RECORD_OFFSET_BYTES * definedFunction
            val recordOffset = bytes.intAt(directoryEntry).toLong() and UNSIGNED_INT_MASK
            if (recordOffset < previousRecordOffset) {
                return null
            }
            previousRecordOffset = recordOffset
        }
        if (previousRecordOffset != bytes.size - recordsStart) {
            return null
        }

        return TrapSites(bytes, bytes.intAt(FIRST_DEFINED_FUNCTION_OFFSET), functionCount.toInt())
    }
}

@InternalChasmApi
fun trapSitesResource(
    resourceRoot: String,
): String = "$resourceRoot.$TRAP_SITES_EXTENSION"

@InternalChasmApi
const val TRAP_SITES_EXTENSION = "sites"

private class GrowableByteWriter {

    private var bytes = ByteArray(INITIAL_WRITER_CAPACITY)

    var size = 0
        private set

    fun writeInt(value: Int) {
        writeByte(value ushr 24)
        writeByte(value ushr 16)
        writeByte(value ushr 8)
        writeByte(value)
    }

    fun writeUnsigned(value: Int) {
        require(value >= 0) { "negative unsigned value $value" }
        var remaining = value
        while (remaining >= 0x80) {
            writeByte(remaining and 0x7F or 0x80)
            remaining = remaining ushr 7
        }
        writeByte(remaining)
    }

    fun writeUnsignedLong(value: Long) {
        var remaining = value
        while (remaining ushr 7 != 0L) {
            writeByte((remaining and 0x7FL or 0x80L).toInt())
            remaining = remaining ushr 7
        }
        writeByte(remaining.toInt())
    }

    fun writeSigned(value: Int) {
        writeUnsigned((value shl 1) xor (value shr 31))
    }

    fun patchInt(
        offset: Int,
        value: Int,
    ) {
        bytes[offset] = (value ushr 24).toByte()
        bytes[offset + 1] = (value ushr 16).toByte()
        bytes[offset + 2] = (value ushr 8).toByte()
        bytes[offset + 3] = value.toByte()
    }

    fun toByteArray(): ByteArray {
        return bytes.copyOf(size)
    }

    private fun writeByte(value: Int) {
        if (size == bytes.size) {
            bytes = bytes.copyOf(bytes.size * 2)
        }
        bytes[size++] = value.toByte()
    }
}

private fun ByteArray.intAt(offset: Int): Int {
    return (this[offset].toInt() and 0xFF shl 24) or
        (this[offset + 1].toInt() and 0xFF shl 16) or
        (this[offset + 2].toInt() and 0xFF shl 8) or
        (this[offset + 3].toInt() and 0xFF)
}

internal fun ByteArrayOutputStream.writeInt(
    value: Int,
) {
    write(value ushr 24)
    write(value ushr 16)
    write(value ushr 8)
    write(value)
}

internal fun ByteArrayOutputStream.writeUnsigned(
    value: Int,
) {
    require(value >= 0) { "negative unsigned value $value" }
    var remaining = value
    while (remaining >= 0x80) {
        write(remaining and 0x7F or 0x80)
        remaining = remaining ushr 7
    }
    write(remaining)
}

internal class Reader(
    private val bytes: ByteArray,
    private var position: Int = 0,
    private val end: Int = bytes.size,
) {

    fun int(): Int {
        var value = 0
        repeat(4) { value = (value shl 8) or byte() }
        return value
    }

    fun unsigned(): Int {
        var result = 0
        var shift = 0
        while (true) {
            val byte = byte()
            require(shift < 35) { "varint too long" }
            result = result or ((byte and 0x7F) shl shift)
            if (byte and 0x80 == 0) return result
            shift += 7
        }
    }

    fun unsignedLong(): Long {
        var result = 0L
        var shift = 0
        while (true) {
            val byte = byte()
            require(shift < 64) { "varint too long" }
            result = result or ((byte and 0x7F).toLong() shl shift)
            if (byte and 0x80 == 0) {
                return result
            }
            shift += 7
        }
    }

    // Every counted value takes at least a byte, so a larger count is corrupt.
    fun count(): Int = unsigned().also { count ->
        require(count in 0..end - position) { "count $count exceeds the remaining bytes" }
    }

    fun signed(): Int {
        val encoded = unsigned()
        return (encoded ushr 1) xor -(encoded and 1)
    }

    fun string(): String {
        val length = count()
        return bytes.decodeToString(position, position + length).also { position += length }
    }

    fun finished(): Boolean {
        return position == end
    }

    private fun byte(): Int {
        require(position < end) { "read past the end" }
        return bytes[position++].toInt() and 0xFF
    }
}

private const val MAGIC = 0x43545332
private const val FIRST_DEFINED_FUNCTION_OFFSET = 4
private const val FUNCTION_COUNT_OFFSET = 8
private const val TRAP_SITES_HEADER_BYTES = 12
private const val RECORD_OFFSET_BYTES = 4
private const val UNSIGNED_INT_MASK = 0xFFFFFFFFL
private const val INITIAL_WRITER_CAPACITY = 1024
