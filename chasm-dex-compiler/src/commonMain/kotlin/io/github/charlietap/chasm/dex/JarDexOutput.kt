package io.github.charlietap.chasm.dex

import io.github.charlietap.chasm.compiled.format.MODULE_EXTENSION
import io.github.charlietap.chasm.compiled.format.TRAP_SITES_EXTENSION
import java.io.FilterOutputStream
import java.io.IOException
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.time.ZoneId
import java.util.jar.JarEntry
import java.util.jar.JarOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry

internal class JarDexOutput(
    private val jar: Path,
    private val compression: DexCompression,
) : AtomicDexOutput {

    private var temporary: Path? = null
    private var stream: JarOutputStream? = null
    private var trackedOutput: PositionTrackingStream? = null

    override fun dexFile(
        name: String,
        bytes: ByteArray,
    ) {

        val layout = when (compression) {
            DexCompression.NONE -> EntryLayout.ALIGNED
            DexCompression.DEFLATE -> EntryLayout.DEFLATED
        }

        entry(name, bytes, layout)
    }

    override fun resource(
        path: String,
        bytes: ByteArray,
    ) {

        val layout = if (path.endsWith(".$MODULE_EXTENSION") || path.endsWith(".$TRAP_SITES_EXTENSION")) {
            EntryLayout.STORED
        } else {
            EntryLayout.DEFLATED
        }

        entry(path, bytes, layout)
    }

    override fun commit() {

        val jarStream = stream ?: open()
        jarStream.close()
        Files.move(checkNotNull(temporary), jar, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)

        temporary = null
        stream = null
        trackedOutput = null
    }

    override fun discard() {

        val _ = runCatching { stream?.close() }
        temporary?.let { staged ->
            val _ = runCatching { Files.deleteIfExists(staged) }
        }

        temporary = null
        stream = null
        trackedOutput = null
    }

    private fun entry(
        name: String,
        bytes: ByteArray,
        layout: EntryLayout,
    ) {

        val jarStream = stream ?: open()
        val offset = checkNotNull(trackedOutput).position

        val jarEntry = JarEntry(name).apply { time = ENTRY_TIME.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }
        when (layout) {
            EntryLayout.DEFLATED -> Unit
            EntryLayout.STORED -> storeUncompressed(jarEntry, bytes)
            EntryLayout.ALIGNED -> {
                storeUncompressed(jarEntry, bytes)
                jarEntry.extra = alignmentExtra(name, offset)
            }
        }

        jarStream.putNextEntry(jarEntry)
        jarStream.write(bytes)
        jarStream.closeEntry()
    }

    private fun storeUncompressed(
        jarEntry: JarEntry,
        bytes: ByteArray,
    ) {
        jarEntry.method = ZipEntry.STORED
        jarEntry.size = bytes.size.toLong()
        jarEntry.compressedSize = bytes.size.toLong()
        jarEntry.crc = CRC32().apply { update(bytes) }.value
    }

    private fun alignmentExtra(
        name: String,
        offset: Long,
    ): ByteArray {

        val magicFieldLength = if (offset == 0L) JAR_MAGIC_FIELD_BYTES else 0
        val unpaddedDataOffset = offset + LOCAL_HEADER_BYTES + name.toByteArray(Charsets.UTF_8).size + magicFieldLength + ALIGNMENT_FIELD_BYTES
        val padding = ((DEX_ALIGNMENT - unpaddedDataOffset % DEX_ALIGNMENT) % DEX_ALIGNMENT).toInt()

        val extra = ByteArray(magicFieldLength + ALIGNMENT_FIELD_BYTES + padding)
        val buffer = ByteBuffer.wrap(extra).order(ByteOrder.LITTLE_ENDIAN)
        if (offset == 0L) {
            buffer.putShort(JAR_MAGIC_ID).putShort(0)
        }
        buffer.putShort(ALIGNMENT_FIELD_ID).putShort((ALIGNMENT_VALUE_BYTES + padding).toShort()).putShort(DEX_ALIGNMENT.toShort())

        return extra
    }

    private fun open(): JarOutputStream {

        val directory = jar.toAbsolutePath().parent
        Files.createDirectories(directory)

        val staged = Files.createTempFile(directory, ".${jar.fileName}-", ".tmp")
        temporary = staged

        val output = Files.newOutputStream(staged)
        if (!staged.toFile().setReadOnly()) {
            output.close()
            throw IOException("$staged cannot be made read-only")
        }

        val tracking = PositionTrackingStream(output.buffered())
        trackedOutput = tracking

        val jarStream = JarOutputStream(tracking)
        stream = jarStream

        return jarStream
    }

    private enum class EntryLayout {
        DEFLATED,
        STORED,
        ALIGNED,
    }

    private class PositionTrackingStream(
        output: OutputStream,
    ) : FilterOutputStream(output) {

        var position = 0L
            private set

        override fun write(byte: Int) {
            out.write(byte)
            position += 1
        }

        override fun write(
            bytes: ByteArray,
            offset: Int,
            length: Int,
        ) {
            out.write(bytes, offset, length)
            position += length
        }
    }

    private companion object {
        val ENTRY_TIME: LocalDateTime = LocalDateTime.of(1980, 2, 1, 0, 0)
        const val LOCAL_HEADER_BYTES = 30
        const val DEX_ALIGNMENT = 4
        const val JAR_MAGIC_ID: Short = 0xCAFE.toShort()
        const val JAR_MAGIC_FIELD_BYTES = 4
        const val ALIGNMENT_FIELD_ID: Short = 0xD935.toShort()
        const val ALIGNMENT_VALUE_BYTES = 2
        const val ALIGNMENT_FIELD_BYTES = 6
    }
}
