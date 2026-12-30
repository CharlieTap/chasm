package io.github.charlietap.chasm.dex

import java.nio.ByteBuffer
import java.nio.ByteOrder

internal class BaselineProfileEncoder {

    fun encode(files: List<DexFileProfile>): ByteArray {

        val sections = listOf(
            Section(DEX_FILES, dexFilesSection(files)),
            Section(CLASSES, classesSection(files)),
            Section(METHODS, methodsSection(files)),
        ).filter { section -> section.bytes.isNotEmpty() }

        val headerBytes = MAGIC.size + Int.SIZE_BYTES + sections.size * SECTION_INFO_BYTES
        val profile = buffer(headerBytes + sections.sumOf { section -> section.bytes.size })

        profile.put(MAGIC).putInt(sections.size)

        var offset = headerBytes
        for (section in sections) {
            profile.putInt(section.type).putInt(offset).putInt(section.bytes.size).putInt(NOT_COMPRESSED)
            offset += section.bytes.size
        }

        for (section in sections) {
            profile.put(section.bytes)
        }

        return profile.array()
    }

    private fun dexFilesSection(files: List<DexFileProfile>): ByteArray {

        val keys = files.map { file -> file.key.encodeToByteArray() }
        val section = buffer(Short.SIZE_BYTES + keys.sumOf { key -> DEX_FILE_BYTES + key.size })

        section.putShort(files.size.toShort())
        files.forEachIndexed { index, file ->
            section.putInt(file.checksum).putInt(file.typeCount).putInt(file.methodCount)
            section.putShort(keys[index].size.toShort()).put(keys[index])
        }

        return section.array()
    }

    private fun classesSection(files: List<DexFileProfile>): ByteArray {

        val defining = files.withIndex().filter { entry -> entry.value.classIndexes.isNotEmpty() }
        val section = buffer(defining.sumOf { entry -> CLASS_RECORD_BYTES + entry.value.classIndexes.size * Short.SIZE_BYTES })

        for ((index, file) in defining) {

            section.putShort(index.toShort()).putShort(file.classIndexes.size.toShort())

            var previous = 0
            for (type in file.classIndexes) {
                section.putShort((type - previous).toShort())
                previous = type
            }
        }

        return section.array()
    }

    private fun methodsSection(files: List<DexFileProfile>): ByteArray {

        val compiled = files.withIndex().filter { entry -> entry.value.methodIndexes.isNotEmpty() }
        val section = buffer(compiled.sumOf { entry -> METHOD_RECORD_BYTES + entry.value.methodIndexes.size * HOT_METHOD_BYTES })

        for ((index, file) in compiled) {

            section.putShort(index.toShort()).putInt(Short.SIZE_BYTES + file.methodIndexes.size * HOT_METHOD_BYTES).putShort(HOT)

            var previous = 0
            for (method in file.methodIndexes) {
                section.putShort((method - previous).toShort()).putShort(NO_INLINE_CACHES)
                previous = method
            }
        }

        return section.array()
    }

    private fun buffer(size: Int): ByteBuffer {
        return ByteBuffer.allocate(size).order(ByteOrder.LITTLE_ENDIAN)
    }

    private class Section(
        val type: Int,
        val bytes: ByteArray,
    )

    private companion object {
        val MAGIC = byteArrayOf(0x70, 0x72, 0x6F, 0x00, 0x30, 0x31, 0x35, 0x00)
        const val DEX_FILES = 0
        const val CLASSES = 2
        const val METHODS = 3
        const val NOT_COMPRESSED = 0
        const val SECTION_INFO_BYTES = 16
        const val DEX_FILE_BYTES = 14
        const val CLASS_RECORD_BYTES = 4
        const val METHOD_RECORD_BYTES = 8
        const val HOT_METHOD_BYTES = 4
        const val HOT: Short = 1
        const val NO_INLINE_CACHES: Short = 0
    }
}
