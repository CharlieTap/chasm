package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.type.ArrayType
import io.github.charlietap.chasm.type.CompositeType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.GlobalType
import io.github.charlietap.chasm.type.HeapType
import io.github.charlietap.chasm.type.Limits
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.PackedType
import io.github.charlietap.chasm.type.RecursiveType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ResultType
import io.github.charlietap.chasm.type.SharedStatus
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.chasm.type.StructType
import io.github.charlietap.chasm.type.SubType
import io.github.charlietap.chasm.type.TableType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.VectorType

internal class TypeEncoder(
    private val heapTypes: HeapTypeEncoder,
) {

    fun write(
        output: TableOutput,
        section: TypeSection,
    ) {

        output.int(section.groupKeys.size)

        var first = 0
        section.groupKeys.forEach { key ->
            val group = section.definedTypes[first].recursiveType

            output.long(key.high)
            output.long(key.low)
            output.int(group.subTypes.size)
            group.subTypes.forEach { subType -> subType(output, subType) }

            first += group.subTypes.size
        }
    }

    fun valueType(
        output: TableOutput,
        type: ValueType,
    ) {
        when (type) {
            is ValueType.Number -> output.byte(type.numberType.ordinal)
            is ValueType.Vector -> output.byte(V128)
            is ValueType.Reference -> referenceType(output, type.referenceType)
            is ValueType.Bottom -> error("a bottom type is not declarable")
        }
    }

    fun referenceType(
        output: TableOutput,
        type: ReferenceType,
    ) {
        output.byte(if (type is ReferenceType.Ref) REF else REF_NULL)
        heapType(output, type.heapType)
    }

    fun tableType(
        output: TableOutput,
        type: TableType,
    ) {
        addressType(output, type.addressType)
        referenceType(output, type.referenceType)
        limits(output, type.limits)
    }

    fun memoryType(
        output: TableOutput,
        type: MemoryType,
    ) {
        addressType(output, type.addressType)
        limits(output, type.limits)
        output.byte(type.shared.ordinal)
    }

    fun globalType(
        output: TableOutput,
        type: GlobalType,
    ) {
        valueType(output, type.valueType)
        output.byte(type.mutability.ordinal)
    }

    private fun subType(
        output: TableOutput,
        subType: SubType,
    ) {

        output.byte(if (subType is SubType.Final) 1 else 0)
        output.int(subType.superTypes.size)
        subType.superTypes.forEach { superType -> heapType(output, superType) }

        when (val composite = subType.compositeType) {
            is CompositeType.Function -> {
                output.byte(FUNCTION_COMPOSITE)
                resultType(output, composite.functionType.params)
                resultType(output, composite.functionType.results)
            }
            is CompositeType.Struct -> {
                output.byte(STRUCT_COMPOSITE)
                output.int(composite.structType.fields.size)
                composite.structType.fields.forEach { field -> fieldType(output, field) }
            }
            is CompositeType.Array -> {
                output.byte(ARRAY_COMPOSITE)
                fieldType(output, composite.arrayType.fieldType)
            }
        }
    }

    private fun resultType(
        output: TableOutput,
        type: ResultType,
    ) {
        output.int(type.types.size)
        type.types.forEach { valueType -> valueType(output, valueType) }
    }

    private fun fieldType(
        output: TableOutput,
        type: FieldType,
    ) {

        when (val storage = type.storageType) {
            is StorageType.Packed -> output.byte(if (storage.type == PackedType.I8) I8 else I16)
            is StorageType.Value -> valueType(output, storage.type)
        }

        output.byte(type.mutability.ordinal)
    }

    private fun heapType(
        output: TableOutput,
        type: HeapType,
    ) {

        val code = heapTypes.encode(type)

        output.byte((code ushr 32).toInt())
        output.int(code.toInt())
    }

    private fun addressType(
        output: TableOutput,
        type: AddressType,
    ) {
        output.byte(if (type == AddressType.I64) I64_ADDRESS else I32_ADDRESS)
    }

    private fun limits(
        output: TableOutput,
        limits: Limits,
    ) {

        val max = limits.max

        output.long(limits.min.toLong())
        output.byte(if (max == null) 0 else 1)
        output.long(max?.toLong() ?: 0L)
    }
}

internal class TypeDecoder(
    private val heapTypes: HeapTypeDecoder,
) {

    fun read(input: TableInput): TypeSection {

        val groupCount = input.count(GROUP_HEADER_BYTES)
        val keys = ArrayList<TypeGroupKey>(groupCount)
        val types = ArrayList<DefinedType>()

        repeat(groupCount) {

            keys += TypeGroupKey(input.long(), input.long())

            val members = input.count(Byte.SIZE_BYTES)
            val group = RecursiveType(emptyList(), RecursiveType.State.CLOSED)
            val first = types.size
            repeat(members) { member -> types += DefinedType(group, member, first + member) }

            group.subTypes = List(members) { subType(input, types) }
        }

        return TypeSection(types, keys)
    }

    fun valueType(
        input: TableInput,
        types: List<DefinedType>,
    ): ValueType {
        return when (val tag = input.byte()) {
            V128 -> ValueType.Vector(VectorType.V128)
            REF, REF_NULL -> ValueType.Reference(referenceType(tag, input, types))
            in NumberType.entries.indices -> ValueType.Number(NumberType.entries[tag])
            else -> throw MalformedModuleTableException("unknown value type $tag")
        }
    }

    fun referenceType(
        input: TableInput,
        types: List<DefinedType>,
    ): ReferenceType {
        return referenceType(input.byte(), input, types)
    }

    fun tableType(
        input: TableInput,
        types: List<DefinedType>,
    ): TableType {
        return TableType(addressType(input), referenceType(input, types), limits(input))
    }

    fun memoryType(input: TableInput): MemoryType {
        return MemoryType(addressType(input), limits(input), SharedStatus.entries[input.ordinal(SharedStatus.entries.size)])
    }

    fun globalType(
        input: TableInput,
        types: List<DefinedType>,
    ): GlobalType {
        return GlobalType(valueType(input, types), Mutability.entries[input.ordinal(Mutability.entries.size)])
    }

    private fun subType(
        input: TableInput,
        types: List<DefinedType>,
    ): SubType {

        val final = input.flag()
        val supers = List(input.count(Byte.SIZE_BYTES)) { heapType(input, types) }
        val composite = when (val kind = input.byte()) {
            FUNCTION_COMPOSITE -> CompositeType.Function(FunctionType(resultType(input, types), resultType(input, types)))
            STRUCT_COMPOSITE -> CompositeType.Struct(StructType(List(input.count(FIELD_BYTES)) { fieldType(input, types) }))
            ARRAY_COMPOSITE -> CompositeType.Array(ArrayType(fieldType(input, types)))
            else -> throw MalformedModuleTableException("unknown composite type $kind")
        }

        return if (final) SubType.Final(supers, composite) else SubType.Open(supers, composite)
    }

    private fun resultType(
        input: TableInput,
        types: List<DefinedType>,
    ): ResultType {
        return ResultType(List(input.count(Byte.SIZE_BYTES)) { valueType(input, types) })
    }

    private fun fieldType(
        input: TableInput,
        types: List<DefinedType>,
    ): FieldType {

        val storage = when (val tag = input.byte()) {
            I8 -> StorageType.Packed(PackedType.I8)
            I16 -> StorageType.Packed(PackedType.I16)
            V128 -> StorageType.Value(ValueType.Vector(VectorType.V128))
            REF, REF_NULL -> StorageType.Value(ValueType.Reference(referenceType(tag, input, types)))
            in NumberType.entries.indices -> StorageType.Value(ValueType.Number(NumberType.entries[tag]))
            else -> throw MalformedModuleTableException("unknown storage type $tag")
        }

        return FieldType(storage, Mutability.entries[input.ordinal(Mutability.entries.size)])
    }

    private fun referenceType(
        tag: Int,
        input: TableInput,
        types: List<DefinedType>,
    ): ReferenceType {

        val heapType = heapType(input, types)

        return when (tag) {
            REF -> ReferenceType.Ref(heapType)
            REF_NULL -> ReferenceType.RefNull(heapType)
            else -> throw MalformedModuleTableException("unknown reference type $tag")
        }
    }

    private fun heapType(
        input: TableInput,
        types: List<DefinedType>,
    ): HeapType {

        val kind = input.byte().toLong()
        val value = input.int().toLong() and UNSIGNED_INT

        return heapTypes.decode((kind shl 32) or value, types)
    }

    private fun limits(input: TableInput): Limits {

        val min = input.long().toULong()
        val hasMax = input.flag()
        val max = input.long().toULong()

        return Limits(min, if (hasMax) max else null)
    }

    private fun addressType(input: TableInput): AddressType {
        return when (val tag = input.byte()) {
            I32_ADDRESS -> AddressType.I32
            I64_ADDRESS -> AddressType.I64
            else -> throw MalformedModuleTableException("unknown address type $tag")
        }
    }
}

private const val V128 = 4
private const val REF = 5
private const val REF_NULL = 6
private const val I8 = 7
private const val I16 = 8
private const val FUNCTION_COMPOSITE = 0
private const val STRUCT_COMPOSITE = 1
private const val ARRAY_COMPOSITE = 2
private const val I32_ADDRESS = 0
private const val I64_ADDRESS = 1
private const val GROUP_HEADER_BYTES = 20
private const val FIELD_BYTES = 2
