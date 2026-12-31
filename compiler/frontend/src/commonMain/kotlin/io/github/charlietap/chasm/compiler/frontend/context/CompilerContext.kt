package io.github.charlietap.chasm.compiler.frontend.context

import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.ast.module.toInt
import io.github.charlietap.chasm.compiler.frontend.IndirectCallTargets
import io.github.charlietap.chasm.compiler.frontend.indirectCallTargets
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.Types

internal class CompilerContext(
    val module: Module,
    val globalTypes: IntArray = IntArray(0),
    val tableTypes: IntArray = IntArray(0),
    val tagTypes: IntArray = IntArray(0),
    val functionTypes: IntArray = IntArray(0),
    val importedFunctionCount: Int = 0,
    val indirectCallTargets: IndirectCallTargets? = null,
) {
    val moduleTypes: ModuleTypes = module.types
    val types: Types = moduleTypes.types
}

internal fun createCompilerContext(
    module: Module,
    devirtualiseIndirectCalls: Boolean,
): CompilerContext {
    return createCompilerContext(module, if (devirtualiseIndirectCalls) indirectCallTargets(module) else null)
}

internal fun createCompilerContext(
    module: Module,
    indirectCallTargets: IndirectCallTargets?,
): CompilerContext {

    val imports = module.imports.map { import -> import.descriptor }
    val globals = imports.filterIsInstance<Import.Descriptor.Global>().map { global -> global.type.bits }
    val tables = imports.filterIsInstance<Import.Descriptor.Table>().map { table -> table.type.referenceType.bits }
    val tags = imports.filterIsInstance<Import.Descriptor.Tag>().map { tag -> tag.type } + module.tags.map { tag -> tag.type }

    return CompilerContext(
        module = module,
        globalTypes = (globals + module.globals.map { global -> global.type.bits }).toIntArray(),
        tableTypes = (tables + module.tables.map { table -> table.type.referenceType.bits }).toIntArray(),
        tagTypes = IntArray(tags.size) { index -> module.types.id(tags[index].typeIndex.toInt()) },
        functionTypes = functionTypes(module),
        importedFunctionCount = imports.count { descriptor -> descriptor is Import.Descriptor.Function },
        indirectCallTargets = indirectCallTargets,
    )
}

internal fun functionTypes(module: Module): IntArray {

    val imported = module.imports.mapNotNull { import -> import.descriptor as? Import.Descriptor.Function }

    return IntArray(imported.size + module.functions.size) { index ->
        val typeIndex = if (index < imported.size) imported[index].typeIndex else module.functions[index - imported.size].typeIndex
        module.types.id(typeIndex.toInt())
    }
}
