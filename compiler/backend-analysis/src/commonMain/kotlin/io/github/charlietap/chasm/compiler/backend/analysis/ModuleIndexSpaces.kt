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
import io.github.charlietap.chasm.type.ext.functionType
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.chasm.type.table.CanonicalResultType
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.TypeWord

@InternalChasmApi
class ModuleIndexSpaces(
    module: Module,
) {

    val types: ModuleTypes = module.types

    private val functionTypes: Array<CanonicalFunctionType?> = Array(types.table.size) { id ->
        if (types.table.compositeKind(id) == CompositeKind.Function) types.table.functionType(id) else null
    }

    private val functionTypeIndices: List<Int> = module.imports.mapNotNull { import ->
        (import.descriptor as? Import.Descriptor.Function)?.typeIndex?.toInt()
    } + module.functions.map { function -> function.typeIndex.toInt() }

    private val globalTypes: List<TypeWord> = module.imports.mapNotNull { import ->
        (import.descriptor as? Import.Descriptor.Global)?.type?.storage
    } + module.globals.map { global -> global.type.storage }

    private val tagTypes: List<CanonicalFunctionType> = module.imports.mapNotNull { import ->
        (import.descriptor as? Import.Descriptor.Tag)?.type?.let { type -> functionType(TypeIndex(type.typeIndex.toInt())) }
    } + module.tags.map { tag -> functionType(TypeIndex(tag.type.typeIndex.toInt())) }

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

    val typeCount: Int = types.count

    fun functionTypeIndex(index: FunctionIndex): TypeIndex {
        return TypeIndex(functionTypeIndices[index.index])
    }

    fun functionType(
        index: FunctionIndex,
    ): CanonicalFunctionType = functionType(TypeIndex(functionTypeIndices[index.index]))

    fun isFunctionType(index: TypeIndex): Boolean {
        return functionTypes[types.id(index.index)] != null
    }

    fun functionType(
        index: TypeIndex,
    ): CanonicalFunctionType =
        checkNotNull(functionTypes[types.id(index.index)]) { "type ${index.index} is not a function type" }

    fun globalType(
        index: GlobalIndex,
    ): TypeWord = globalTypes[index.index]

    fun isImported(
        index: TagIndex,
    ): Boolean = index.index < importedTagCount

    fun tagFieldTypes(
        index: TagIndex,
    ): CanonicalResultType = tagTypes[index.index].parameters

    fun tagFieldCount(
        index: TagIndex,
    ): Int = tagTypes[index.index].parameters.size

    fun structFieldCount(index: TypeIndex): Int {
        return types.table.fieldCount(types.id(index.index))
    }

    fun structFieldType(
        index: TypeIndex,
        field: Int,
    ): TypeWord = types.table.field(types.id(index.index), field).unpacked

    fun arrayElement(
        index: TypeIndex,
    ): TypeWord = types.table.field(types.id(index.index), 0)

    fun arrayElementType(
        index: TypeIndex,
    ): TypeWord = arrayElement(index).unpacked
}

private const val MAX_PAGES = 65_536uL

private const val PAGE_BYTES = 65_536uL
