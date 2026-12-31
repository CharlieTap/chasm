package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.ast.module.Export
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.toInt
import io.github.charlietap.chasm.compiled.format.ExportRow
import io.github.charlietap.chasm.compiled.format.ImportRow
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.TypeWord

internal class InterfaceRows(
    private val declarations: ModuleDeclarations,
) {

    private val functionTypes = imported<Import.Descriptor.Function, Int> { descriptor -> descriptor.typeIndex.toInt() } +
        declarations.functionTypeIndices.asList()
    private val tableTypes = imported<Import.Descriptor.Table, CanonicalTableType> { descriptor -> descriptor.type } +
        declarations.tables.map { table -> table.type }
    private val memoryTypes = imported<Import.Descriptor.Memory, MemoryType> { descriptor -> descriptor.type } +
        declarations.memories
    private val globalTypes = imported<Import.Descriptor.Global, TypeWord> { descriptor -> descriptor.type } +
        declarations.globals.map { global -> global.type }
    private val tagTypes = imported<Import.Descriptor.Tag, Int> { descriptor -> descriptor.type.typeIndex.toInt() } +
        declarations.tags.map { tag -> tag.typeIndex.toInt() }

    fun imports(): List<ImportRow> {
        return declarations.imports.map { import ->
            val moduleName = import.moduleName.name
            val entityName = import.entityName.name
            when (val descriptor = import.descriptor) {
                is Import.Descriptor.Function -> ImportRow.Function(moduleName, entityName, descriptor.typeIndex.idx.toInt())
                is Import.Descriptor.Table -> ImportRow.Table(moduleName, entityName, descriptor.type)
                is Import.Descriptor.Memory -> ImportRow.Memory(moduleName, entityName, descriptor.type)
                is Import.Descriptor.Global -> ImportRow.Global(moduleName, entityName, descriptor.type)
                is Import.Descriptor.Tag -> ImportRow.Tag(moduleName, entityName, descriptor.type.typeIndex.toInt())
            }
        }
    }

    fun exports(): List<ExportRow> {
        return declarations.exports.map { export ->
            val name = export.name.name
            when (val descriptor = export.descriptor) {
                is Export.Descriptor.Function -> {
                    val index = descriptor.functionIndex.idx.toInt()
                    ExportRow.Function(
                        name = name,
                        index = index,
                        type = functionTypes[index],
                        functionName = declarations.names.functionName(index),
                        localNames = declarations.names.exportedLocalNames[index],
                    )
                }
                is Export.Descriptor.Table -> {
                    val index = descriptor.tableIndex.idx.toInt()
                    ExportRow.Table(name, index, tableTypes[index])
                }
                is Export.Descriptor.Memory -> {
                    val index = descriptor.memoryIndex.idx.toInt()
                    ExportRow.Memory(name, index, memoryTypes[index])
                }
                is Export.Descriptor.Global -> {
                    val index = descriptor.globalIndex.idx.toInt()
                    ExportRow.Global(name, index, globalTypes[index])
                }
                is Export.Descriptor.Tag -> {
                    val index = descriptor.tagIndex.idx.toInt()
                    ExportRow.Tag(name, index, tagTypes[index])
                }
            }
        }
    }

    private inline fun <reified T : Import.Descriptor, R> imported(type: (T) -> R): List<R> {
        return declarations.imports.mapNotNull { import -> (import.descriptor as? T)?.let(type) }
    }
}
