package io.github.charlietap.chasm.compiler.backend.analysis

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.ast.module.Export
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.ast.module.toInt
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.cir.GlobalIndex
import io.github.charlietap.chasm.cir.MemoryIndex
import io.github.charlietap.chasm.cir.TagIndex
import io.github.charlietap.chasm.cir.TypeIndex
import io.github.charlietap.chasm.runtime.ext.defaultBits
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.type.ext.arrayType
import io.github.charlietap.chasm.type.ext.functionType
import io.github.charlietap.chasm.type.ext.structType

@InternalChasmApi
class ModuleIndexSpaces(
    module: Module,
) {

    val definedTypes: List<DefinedType> = module.definedTypes

    private val functionTypeIndices: List<Int> = module.imports.mapNotNull { import ->
        (import.descriptor as? Import.Descriptor.Function)?.typeIndex?.toInt()
    } + module.functions.map { function -> function.typeIndex.toInt() }

    private val globalTypes: List<ValueType> = module.imports.mapNotNull { import ->
        (import.descriptor as? Import.Descriptor.Global)?.type?.valueType
    } + module.globals.map { global -> global.type.valueType }

    private val tagTypes: List<FunctionType> = module.imports.mapNotNull { import ->
        (import.descriptor as? Import.Descriptor.Tag)?.type?.functionType
    } + module.tags.map { tag -> tag.type.functionType }

    val importedFunctionCount: Int = module.imports.count { import -> import.descriptor is Import.Descriptor.Function }

    private val importedTagCount: Int = module.imports.count { import -> import.descriptor is Import.Descriptor.Tag }

    val functionCount: Int = functionTypeIndices.size

    val memoryCount: Int = module.imports.count { import -> import.descriptor is Import.Descriptor.Memory } + module.memories.size

    val tableCount: Int = module.imports.count { import -> import.descriptor is Import.Descriptor.Table } + module.tables.size

    val globalCount: Int = globalTypes.size

    val tagCount: Int = tagTypes.size

    val elementCount: Int = module.elementSegments.size

    val dataCount: Int = module.dataSegments.size

    val declaredReferences: BooleanArray = BooleanArray(functionCount).also { referenced ->
        val expressions = module.elementSegments.flatMap { segment -> segment.initExpressions } +
            module.globals.map { global -> global.initExpression } +
            module.tables.map { table -> table.initExpression }
        expressions.forEach { expression ->
            expression.instructions.forEach { instruction ->
                if (instruction is ReferenceInstruction.RefFunc) referenced[instruction.funcIdx.idx.toInt()] = true
            }
        }
        module.exports.forEach { export ->
            val descriptor = export.descriptor
            if (descriptor is Export.Descriptor.Function) referenced[descriptor.functionIndex.idx.toInt()] = true
        }
    }

    private val memoryMinimumPages: List<ULong> = module.imports.mapNotNull { import ->
        (import.descriptor as? Import.Descriptor.Memory)?.type?.limits?.min
    } + module.memories.map { memory -> memory.type.limits.min }

    fun memoryMinimumBytes(index: MemoryIndex): Long {
        return (minOf(memoryMinimumPages[index.index], MAX_PAGES) * PAGE_BYTES).toLong()
    }

    fun isImported(
        index: FunctionIndex,
    ): Boolean = index.index < importedFunctionCount

    val typeCount: Int = definedTypes.size

    fun functionTypeIndex(index: FunctionIndex): TypeIndex {
        return TypeIndex(functionTypeIndices[index.index])
    }

    fun functionType(
        index: FunctionIndex,
    ): FunctionType = functionType(TypeIndex(functionTypeIndices[index.index]))

    fun isFunctionType(index: TypeIndex): Boolean {
        return definedTypes[index.index].functionType() != null
    }

    fun functionType(
        index: TypeIndex,
    ): FunctionType =
        checkNotNull(definedTypes[index.index].functionType()) { "type ${index.index} is not a function type" }

    fun globalType(
        index: GlobalIndex,
    ): ValueType = globalTypes[index.index]

    fun isImported(
        index: TagIndex,
    ): Boolean = index.index < importedTagCount

    fun tagFieldTypes(
        index: TagIndex,
    ): List<ValueType> = tagTypes[index.index].params.types

    fun tagFieldCount(
        index: TagIndex,
    ): Int = tagTypes[index.index].params.types.size

    fun structFields(
        index: TypeIndex,
    ): List<FieldType> =
        checkNotNull(definedTypes[index.index].structType()) { "type ${index.index} is not a struct type" }.fields

    fun structFieldType(
        index: TypeIndex,
        field: Int,
    ): ValueType = structFields(index)[field].valueType()

    fun structDefaultValues(index: TypeIndex): LongArray {
        val fields = structFields(index)
        return LongArray(fields.size) { field -> fields[field].requireDefault() }
    }

    fun arrayElement(
        index: TypeIndex,
    ): FieldType =
        checkNotNull(definedTypes[index.index].arrayType()) { "type ${index.index} is not an array type" }.fieldType

    fun arrayElementType(
        index: TypeIndex,
    ): ValueType = arrayElement(index).valueType()

    fun arrayDefault(
        index: TypeIndex,
    ): Long = arrayElement(index).requireDefault()

    private fun FieldType.requireDefault(): Long = checkNotNull(defaultBits()) { "field type $this has no default value" }

    private fun FieldType.valueType(): ValueType = when (val storage = storageType) {
        is StorageType.Packed -> ValueType.Number(NumberType.I32)
        is StorageType.Value -> storage.type
    }
}

private const val MAX_PAGES = 65_536uL

private const val PAGE_BYTES = 65_536uL
