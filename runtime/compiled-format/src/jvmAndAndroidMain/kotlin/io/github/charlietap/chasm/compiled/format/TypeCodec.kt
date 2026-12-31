package io.github.charlietap.chasm.compiled.format

import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.type.Limits
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.SharedStatus
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types

internal class TypeEncoder {

    fun write(
        output: TableOutput,
        section: TypeSection,
    ) {
        output.ints(section.moduleTypes.ids())
        output.ints(section.moduleTypes.table.toInts())
        section.groupKeys.forEach { key ->
            output.long(key.high)
            output.long(key.low)
        }
    }

    fun word(
        output: TableOutput,
        type: TypeWord,
    ) {
        output.int(type.bits)
    }

    fun tableType(
        output: TableOutput,
        type: CanonicalTableType,
    ) {
        addressType(output, type.addressType)
        word(output, type.referenceType)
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

internal class TypeDecoder {

    fun read(input: TableInput): TypeSection {

        val ids = input.ints()
        val types = Types.read(input.ints())
            ?: throw MalformedModuleTableException("the type table is damaged")
        val unknown = ids.firstOrNull { id -> id !in 0 until types.size }
        if (unknown != null) {
            throw MalformedModuleTableException("a type index names type $unknown, which the table does not have")
        }

        val keys = List(types.recursiveTypes().size) {
            TypeGroupKey(input.long(), input.long())
        }

        return TypeSection(ModuleTypes(types, ids, invalid = null), keys)
    }

    fun globalType(
        input: TableInput,
        types: Types,
    ): TypeWord {

        val type = TypeWord(input.int())
        if (!types.isValueType(type.storage)) {
            throw MalformedModuleTableException("unknown value type ${type.bits}")
        }

        return type
    }

    fun referenceType(
        input: TableInput,
        types: Types,
    ): TypeWord {

        val type = TypeWord(input.int())
        if (!type.isReference || !types.isValueType(type)) {
            throw MalformedModuleTableException("unknown reference type ${type.bits}")
        }

        return type
    }

    fun tableType(
        input: TableInput,
        types: Types,
    ): CanonicalTableType {
        return CanonicalTableType(addressType(input), referenceType(input, types), limits(input))
    }

    fun memoryType(input: TableInput): MemoryType {
        return MemoryType(addressType(input), limits(input), SharedStatus.entries[input.ordinal(SharedStatus.entries.size)])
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

private const val I32_ADDRESS = 0
private const val I64_ADDRESS = 1
