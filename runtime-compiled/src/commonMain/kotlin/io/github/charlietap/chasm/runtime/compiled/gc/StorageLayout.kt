package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.runtime.compiled.gc.storage.F32Array
import io.github.charlietap.chasm.runtime.compiled.gc.storage.F64Array
import io.github.charlietap.chasm.runtime.compiled.gc.storage.I16Array
import io.github.charlietap.chasm.runtime.compiled.gc.storage.I32Array
import io.github.charlietap.chasm.runtime.compiled.gc.storage.I64Array
import io.github.charlietap.chasm.runtime.compiled.gc.storage.I8Array
import io.github.charlietap.chasm.runtime.compiled.gc.storage.RefArray
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.PackedType
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.chasm.type.ValueType

@InternalChasmApi
sealed interface StorageLayout

internal data class StorageLane(
    val index: Int,
    val spilled: Boolean,
)

internal data class StorageField(
    val type: FieldType,
    val lanes: List<StorageLane>,
)

internal fun interface StructAllocator {

    fun newStruct(rtt: Rtt): CompiledStruct
}

internal class StructStorageLayout(
    val fields: List<StorageField>,
    val bytes: Int,
    private val allocator: StructAllocator,
) : StorageLayout {

    private val fieldLanes: Array<Array<StorageLane>> = Array(fields.size) { index -> fields[index].lanes.toTypedArray() }

    private val isReferenceField = BooleanArray(fields.size) { index -> holdsReference(fields[index].type) }

    private val packedMasks = IntArray(fields.size) { index -> packedMask(fields[index].type) }

    val referenceFields: IntArray = fields.indices.filter { index -> isReferenceField[index] }.toIntArray()

    private val isInlineNumberField = BooleanArray(fields.size) { index ->
        !isReferenceField[index] && fields[index].lanes.none { lane -> lane.spilled }
    }

    private val laneDestinations = IntArray(MAX_INLINE_INT_LANES) { UNUSED_LANE }.also { destinations ->
        fields.forEachIndexed { index, field ->
            if (isInlineNumberField[index]) {
                val lanes = field.lanes
                if (lanes.size == 1) {
                    destinations[lanes[0].index] = (index shl DESTINATION_FIELD_SHIFT) or WHOLE_FIELD
                } else {
                    destinations[lanes[0].index] = (index shl DESTINATION_FIELD_SHIFT) or LOW_HALF
                    destinations[lanes[1].index] = (index shl DESTINATION_FIELD_SHIFT) or HIGH_HALF
                }
            }
        }
    }

    private val perFieldReads = fields.indices.filterNot { index -> isInlineNumberField[index] }.toIntArray()

    fun newStruct(rtt: Rtt): CompiledStruct {
        return allocator.newStruct(rtt)
    }

    fun readBitsInBulk(
        struct: CompiledStruct,
        offset: Int,
        buffer: LongArray,
        bufferOffset: Int,
        count: Int,
    ) {

        struct.readNumberLanes(laneDestinations, buffer, bufferOffset - offset, bufferOffset, bufferOffset + count)

        for (index in perFieldReads) {
            if (index >= offset && index < offset + count) {
                buffer[bufferOffset + index - offset] = readBits(struct, index)
            }
        }
    }

    fun readBits(
        struct: CompiledStruct,
        index: Int,
    ): Long {

        val lanes = numberLanes(index)
        val low = readInt(struct, lanes[0])

        return if (lanes.size == 1) {
            low.toLong()
        } else {
            (low.toLong() and LOW_BITS) or (readInt(struct, lanes[1]).toLong() shl Int.SIZE_BITS)
        }
    }

    fun readReference(
        struct: CompiledStruct,
        index: Int,
    ): Any? {

        val lane = referenceLane(index)

        return if (lane.spilled) struct.readSpilledReference(lane.index) else struct.readReference(lane.index)
    }

    fun writeBits(
        struct: CompiledStruct,
        index: Int,
        value: Long,
    ) {

        val lanes = numberLanes(index)

        if (lanes.size == 1) {
            writeInt(struct, lanes[0], value.toInt() and packedMask(fields[index].type))
        } else {
            writeInt(struct, lanes[0], value.toInt())
            writeInt(struct, lanes[1], (value ushr Int.SIZE_BITS).toInt())
        }
    }

    fun writeReference(
        struct: CompiledStruct,
        index: Int,
        value: Any?,
    ) {

        val lane = referenceLane(index)

        if (lane.spilled) {
            struct.writeSpilledReference(lane.index, value)
        } else {
            struct.writeReference(lane.index, value)
        }
    }

    fun fill(
        struct: CompiledStruct,
        fields: LongArray,
        references: Array<Any?>,
    ) {
        for (index in fieldLanes.indices) {

            val lanes = fieldLanes[index]
            val first = lanes[0]

            if (isReferenceField[index]) {
                if (first.spilled) {
                    struct.writeSpilledReference(first.index, references[index])
                } else {
                    struct.writeReference(first.index, references[index])
                }
            } else if (lanes.size == 1) {
                writeInt(struct, first, fields[index].toInt() and packedMasks[index])
            } else {
                val bits = fields[index]
                writeInt(struct, first, bits.toInt())
                writeInt(struct, lanes[1], (bits ushr Int.SIZE_BITS).toInt())
            }
        }
    }

    private fun numberLanes(index: Int): Array<StorageLane> {

        checkFieldIndex(index)
        if (isReferenceField[index]) {
            throw referenceFieldError(index)
        }

        return fieldLanes[index]
    }

    private fun referenceLane(index: Int): StorageLane {

        checkFieldIndex(index)
        if (!isReferenceField[index]) {
            throw numberFieldError(index)
        }

        return fieldLanes[index][0]
    }

    private fun checkFieldIndex(index: Int) {
        if (index < 0 || index >= fieldLanes.size) {
            throw fieldIndexError(index)
        }
    }

    private fun readInt(
        struct: CompiledStruct,
        lane: StorageLane,
    ): Int {
        return if (lane.spilled) struct.readSpilledInt(lane.index) else struct.readInt(lane.index)
    }

    private fun writeInt(
        struct: CompiledStruct,
        lane: StorageLane,
        value: Int,
    ) {
        if (lane.spilled) {
            struct.writeSpilledInt(lane.index, value)
        } else {
            struct.writeInt(lane.index, value)
        }
    }

    private fun holdsReference(type: FieldType): Boolean {
        return (type.storageType as? StorageType.Value)?.type is ValueType.Reference
    }

    private fun packedMask(type: FieldType): Int {
        return when ((type.storageType as? StorageType.Packed)?.type) {
            PackedType.I8 -> I8_MASK
            PackedType.I16 -> I16_MASK
            null -> ALL_BITS
        }
    }

    private companion object {
        const val I8_MASK = 0xFF
        const val I16_MASK = 0xFFFF
        const val ALL_BITS = -1
    }
}

internal const val MAX_INLINE_INT_LANES = 23

internal const val MIN_BULK_READ_FIELDS = 2

internal class ArrayStorageLayout(
    val type: FieldType,
    val element: ArrayElement,
) : StorageLayout {

    fun newStorage(length: Int): Any {
        return when (element) {
            ArrayElement.I8 -> ByteArray(length)
            ArrayElement.I16 -> CharArray(length)
            ArrayElement.I32 -> IntArray(length)
            ArrayElement.I64 -> LongArray(length)
            ArrayElement.F32 -> FloatArray(length)
            ArrayElement.F64 -> DoubleArray(length)
            ArrayElement.REFERENCE -> arrayOfNulls<Any>(length)
        }
    }

    @Suppress("UNCHECKED_CAST")
    fun newArray(
        rtt: Rtt,
        storage: Any,
    ): CompiledArray {
        return when (element) {
            ArrayElement.I8 -> I8Array(rtt, storage as ByteArray)
            ArrayElement.I16 -> I16Array(rtt, storage as CharArray)
            ArrayElement.I32 -> I32Array(rtt, storage as IntArray)
            ArrayElement.I64 -> I64Array(rtt, storage as LongArray)
            ArrayElement.F32 -> F32Array(rtt, storage as FloatArray)
            ArrayElement.F64 -> F64Array(rtt, storage as DoubleArray)
            ArrayElement.REFERENCE -> RefArray(rtt, storage as Array<Any?>)
        }
    }
}

internal enum class ArrayElement(
    val storage: Class<*>,
    val shift: Int,
) {
    I8(ByteArray::class.java, 0),
    I16(CharArray::class.java, 1),
    I32(IntArray::class.java, 2),
    I64(LongArray::class.java, 3),
    F32(FloatArray::class.java, 2),
    F64(DoubleArray::class.java, 3),
    REFERENCE(Array<Any?>::class.java, 2),
}
