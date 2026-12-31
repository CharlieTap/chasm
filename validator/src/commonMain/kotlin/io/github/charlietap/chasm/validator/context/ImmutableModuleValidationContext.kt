package io.github.charlietap.chasm.validator.context

import io.github.charlietap.chasm.ast.module.ElementSegment
import io.github.charlietap.chasm.ast.module.Global
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.ast.module.Memory
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.ast.module.ModuleTagType
import io.github.charlietap.chasm.ast.module.Table
import io.github.charlietap.chasm.ast.module.Tag
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.TypeWord

internal class ImmutableModuleValidationContext(
    val config: ModuleConfig,
    val module: Module,
    val types: ModuleTypes,
    val functions: IntArray,
    val globals: List<TypeWord>,
    val memories: List<MemoryType>,
    val tables: List<CanonicalTableType>,
    val tags: List<ModuleTagType>,
    val dataCount: UInt,
    val elems: List<TypeWord>,
    val importedGlobalCount: Int,
    val refs: Set<Index.FunctionIndex>,
)

/** [dataCount] stands in for the data segments of a [module] that does not have them yet. */
internal fun ImmutableModuleValidationContext(
    config: ModuleConfig,
    module: Module,
    dataCount: UInt? = null,
): ImmutableModuleValidationContext {
    val types = module.types
    val functions = mutableListOf<Int>()
    val globals = mutableListOf<TypeWord>()
    val memories = mutableListOf<MemoryType>()
    val tables = mutableListOf<CanonicalTableType>()
    val tags = mutableListOf<ModuleTagType>()

    module.imports.forEach { import ->
        when (val descriptor = import.descriptor) {
            is Import.Descriptor.Function -> functions += types.id(descriptor.typeIndex.idx.toInt())
            is Import.Descriptor.Global -> globals += descriptor.type
            is Import.Descriptor.Memory -> memories += descriptor.type
            is Import.Descriptor.Table -> tables += descriptor.type
            is Import.Descriptor.Tag -> tags += descriptor.type
        }
    }

    val importedGlobalCount = globals.size

    module.functions.mapTo(functions) { function ->
        types.id(function.typeIndex.idx.toInt())
    }
    module.globals.mapTo(globals, Global::type)
    module.memories.mapTo(memories, Memory::type)
    module.tables.mapTo(tables, Table::type)
    module.tags.mapTo(tags, Tag::type)

    return ImmutableModuleValidationContext(
        config = config,
        module = module,
        types = types,
        functions = functions.toIntArray(),
        globals = globals,
        memories = memories,
        tables = tables,
        tags = tags,
        dataCount = dataCount ?: module.dataSegments.size.toUInt(),
        elems = module.elementSegments.map(ElementSegment::type),
        importedGlobalCount = importedGlobalCount,
        refs = collectDeclaredFunctionReferences(module),
    )
}
