package io.github.charlietap.chasm.dex

import io.github.charlietap.chasm.compiler.driver.StagedFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.BitSet
import java.util.zip.CRC32

internal class DexFileProfiler {

    fun profile(file: StagedFile): DexFileProfile {

        val dex = ByteBuffer.wrap(file.bytes).order(ByteOrder.LITTLE_ENDIAN)
        val typeCount = dex.getInt(TYPE_COUNT_POSITION)
        val methodCount = dex.getInt(METHOD_COUNT_POSITION)
        val classDefs = dex.getInt(CLASS_DEFS_OFFSET_POSITION)
        val classes = BitSet(typeCount)
        val methods = BitSet(methodCount)
        val classData = ClassDataReader(file.bytes)

        for (index in 0 until dex.getInt(CLASS_COUNT_POSITION)) {

            val classDef = classDefs + index * CLASS_DEF_BYTES
            classes.set(dex.getInt(classDef))

            val offset = dex.getInt(classDef + CLASS_DATA_OFFSET_POSITION)
            if (offset != 0) {
                classData.seek(offset)
                markMethods(classData, methods)
            }
        }

        return DexFileProfile(
            key = file.name,
            checksum = CRC32().apply { update(file.bytes) }.value.toInt(),
            typeCount = typeCount,
            methodCount = methodCount,
            classIndexes = indexes(classes),
            methodIndexes = indexes(methods),
        )
    }

    private fun markMethods(
        classData: ClassDataReader,
        methods: BitSet,
    ) {

        val staticFields = classData.uleb()
        val instanceFields = classData.uleb()
        val directMethods = classData.uleb()
        val virtualMethods = classData.uleb()

        repeat(staticFields + instanceFields) {
            classData.skip(VALUES_PER_FIELD)
        }

        markCompiled(classData, directMethods, methods)
        markCompiled(classData, virtualMethods, methods)
    }

    private fun markCompiled(
        classData: ClassDataReader,
        count: Int,
        methods: BitSet,
    ) {

        var method = 0

        repeat(count) {
            method += classData.uleb()
            classData.skip(ACCESS_FLAGS_VALUES)
            if (classData.uleb() != 0) {
                methods.set(method)
            }
        }
    }

    private fun indexes(marked: BitSet): IntArray {

        val indexes = IntArray(marked.cardinality())
        var index = marked.nextSetBit(0)

        for (position in indexes.indices) {
            indexes[position] = index
            index = marked.nextSetBit(index + 1)
        }

        return indexes
    }

    private companion object {
        const val TYPE_COUNT_POSITION = 64
        const val METHOD_COUNT_POSITION = 88
        const val CLASS_COUNT_POSITION = 96
        const val CLASS_DEFS_OFFSET_POSITION = 100
        const val CLASS_DEF_BYTES = 32
        const val CLASS_DATA_OFFSET_POSITION = 24
        const val VALUES_PER_FIELD = 2
        const val ACCESS_FLAGS_VALUES = 1
    }
}

private class ClassDataReader(
    private val dex: ByteArray,
) {

    private var position = 0

    fun seek(offset: Int) {
        position = offset
    }

    fun uleb(): Int {

        var value = 0
        var shift = 0

        while (true) {
            val byte = dex[position++].toInt()
            value = value or ((byte and 0x7F) shl shift)
            if (byte >= 0) {
                return value
            }
            shift += 7
        }
    }

    fun skip(values: Int) {
        repeat(values) {
            val _ = uleb()
        }
    }
}
