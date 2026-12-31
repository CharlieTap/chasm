package io.github.charlietap.chasm.embedding.internal

import io.github.charlietap.chasm.host.HostGcType
import io.github.charlietap.chasm.reference.StructReference
import io.github.charlietap.chasm.runtime.heap.WasmHeap
import io.github.charlietap.chasm.runtime.host.withScope
import io.github.charlietap.chasm.type.table.RTT
import io.github.charlietap.chasm.type.table.TypeWord

internal interface StructAccess {

    fun structType(struct: StructReference): HostGcType

    fun readStructField(
        struct: StructReference,
        index: Int,
    ): Long

    fun readStructFields(
        struct: StructReference,
        offset: Int,
        buffer: LongArray,
        bufferOffset: Int,
        count: Int,
    )

    fun readStructReference(
        struct: StructReference,
        index: Int,
    ): Any?

    fun writeStructField(
        struct: StructReference,
        index: Int,
        value: Long,
    )

    fun writeStructReference(
        struct: StructReference,
        index: Int,
        value: Any?,
    )

    fun allocateStruct(
        type: HostGcType,
        fields: LongArray,
        references: Array<Any?>,
    ): StructReference
}

internal class InterpreterStructs(
    private val codec: ReferenceCodec,
    private val heldReferences: HeldReferences,
    private val allocator: GcAllocator,
    private val heap: WasmHeap,
) : StructAccess {

    override fun structType(struct: StructReference): HostGcType {
        return HostGcType(codec.struct(struct).runtimeType)
    }

    override fun readStructField(
        struct: StructReference,
        index: Int,
    ): Long {

        val held = codec.struct(struct)
        val field = heap.structField(HostGcType(held.runtimeType), index)
        require(!field.isReference) { "field $index holds a reference" }

        return withAccessorFailures {
            packedValue(field, heap.getStructFieldTrusted(held.raw, index))
        }
    }

    override fun readStructFields(
        struct: StructReference,
        offset: Int,
        buffer: LongArray,
        bufferOffset: Int,
        count: Int,
    ) {

        val held = codec.struct(struct)
        val type = HostGcType(held.runtimeType)

        withAccessorFailures {
            checkRange(offset, count, heap.structFieldCount(type))
            checkRange(bufferOffset, count, buffer.size)
            for (field in 0 until count) {
                val index = offset + field
                val fieldType = heap.structField(type, index)
                require(!fieldType.isReference) { "field $index holds a reference" }
                buffer[bufferOffset + field] = packedValue(fieldType, heap.getStructFieldTrusted(held.raw, index))
            }
        }
    }

    override fun readStructReference(
        struct: StructReference,
        index: Int,
    ): Any? {

        val held = codec.struct(struct)
        val field = heap.structField(HostGcType(held.runtimeType), index)
        require(field.isReference) { "field $index holds a number" }

        return withAccessorFailures {
            codec.decode(heap.getStructFieldTrusted(held.raw, index))
        }
    }

    override fun writeStructField(
        struct: StructReference,
        index: Int,
        value: Long,
    ) {

        val held = codec.struct(struct)
        val field = heap.structField(HostGcType(held.runtimeType), index)
        require(!field.isReference) { "field $index holds a reference" }
        requireMutable(field, index)

        withAccessorFailures {
            heap.setStructFieldTrusted(held.raw, index, value)
        }
    }

    override fun writeStructReference(
        struct: StructReference,
        index: Int,
        value: Any?,
    ) {

        val held = codec.struct(struct)
        val type = HostGcType(held.runtimeType)
        val field = heap.structField(type, index)
        require(field.isReference) { "field $index holds a number" }
        requireMutable(field, index)

        withAccessorFailures {
            heap.withScope {
                heap.rootScoped(held.raw)
                heap.setStructFieldTrusted(held.raw, index, codec.encode(field, value))
            }
        }
    }

    override fun allocateStruct(
        type: HostGcType,
        fields: LongArray,
        references: Array<Any?>,
    ): StructReference {

        require(heap.isStructType(type)) { "$type is not a struct type" }

        val count = heap.structFieldCount(type)
        val hasReferences = (0 until count).any { index -> heap.structField(type, index).isReference }
        require(fields.size >= count) { "the struct has $count fields" }
        require(!hasReferences || references.size >= count) { "the struct has $count fields" }

        return withAccessorFailures {
            heap.withScope {
                val words = LongArray(count) { index ->
                    val field = heap.structField(type, index)
                    if (field.isReference) {
                        codec.encode(field, references[index])
                    } else {
                        fields[index]
                    }
                }
                heldReferences.struct(allocator.struct(RTT(type.id), words), type.id)
            }
        }
    }

    private fun requireMutable(
        field: TypeWord,
        index: Int,
    ) {
        require(field.isMutable) { "field $index is immutable" }
    }
}
