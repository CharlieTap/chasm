package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.format.ExportRow
import io.github.charlietap.chasm.compiled.format.ImportRow
import io.github.charlietap.chasm.embedding.shapes.ExportDefinition
import io.github.charlietap.chasm.embedding.shapes.FunctionNameData
import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.host.ModuleIndex
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.ExternalType
import io.github.charlietap.chasm.type.TagType

internal class ModuleDefinitions {

    fun imports(declared: ModuleInterface): List<ImportDefinition> {

        var functionCount = 0
        var tableCount = 0
        var memoryCount = 0
        var globalCount = 0
        var tagCount = 0

        return declared.imports.map { import ->
            when (import) {
                is ImportRow.Function -> ImportDefinition(
                    moduleName = import.moduleName,
                    entityName = import.entityName,
                    index = ModuleIndex.FunctionIndex(functionCount++),
                    type = ExternalType.Function(definedType(declared, import.type)),
                )
                is ImportRow.Table -> ImportDefinition(
                    moduleName = import.moduleName,
                    entityName = import.entityName,
                    index = ModuleIndex.TableIndex(tableCount++),
                    type = ExternalType.Table(declared.publicTypes.tableType(import.type)),
                )
                is ImportRow.Memory -> ImportDefinition(
                    moduleName = import.moduleName,
                    entityName = import.entityName,
                    index = ModuleIndex.MemoryIndex(memoryCount++),
                    type = ExternalType.Memory(import.type),
                )
                is ImportRow.Global -> ImportDefinition(
                    moduleName = import.moduleName,
                    entityName = import.entityName,
                    index = ModuleIndex.GlobalIndex(globalCount++),
                    type = ExternalType.Global(declared.publicTypes.globalType(import.type)),
                )
                is ImportRow.Tag -> ImportDefinition(
                    moduleName = import.moduleName,
                    entityName = import.entityName,
                    index = ModuleIndex.TagIndex(tagCount++),
                    type = ExternalType.Tag(tagType(declared, import.type)),
                )
            }
        }
    }

    fun exports(declared: ModuleInterface): List<ExportDefinition> {
        return declared.exports.map { export ->
            when (export) {
                is ExportRow.Function -> ExportDefinition(
                    name = export.name,
                    index = ModuleIndex.FunctionIndex(export.index),
                    type = ExternalType.Function(definedType(declared, export.type)),
                    nameData = nameData(export),
                )
                is ExportRow.Table -> ExportDefinition(
                    name = export.name,
                    index = ModuleIndex.TableIndex(export.index),
                    type = ExternalType.Table(declared.publicTypes.tableType(export.type)),
                )
                is ExportRow.Memory -> ExportDefinition(
                    name = export.name,
                    index = ModuleIndex.MemoryIndex(export.index),
                    type = ExternalType.Memory(export.type),
                )
                is ExportRow.Global -> ExportDefinition(
                    name = export.name,
                    index = ModuleIndex.GlobalIndex(export.index),
                    type = ExternalType.Global(declared.publicTypes.globalType(export.type)),
                )
                is ExportRow.Tag -> ExportDefinition(
                    name = export.name,
                    index = ModuleIndex.TagIndex(export.index),
                    type = ExternalType.Tag(tagType(declared, export.type)),
                )
            }
        }
    }

    private fun nameData(export: ExportRow.Function): FunctionNameData? {

        if (export.functionName == null && export.localNames == null) {
            return null
        }

        return FunctionNameData(export.functionName, export.localNames)
    }

    private fun definedType(
        declared: ModuleInterface,
        typeIndex: Int,
    ): DefinedType {
        return declared.publicTypes.definedType(declared.types.moduleTypes.id(typeIndex))
    }

    private fun tagType(
        declared: ModuleInterface,
        typeIndex: Int,
    ): TagType {
        return TagType(TagType.Attribute.Exception, definedType(declared, typeIndex))
    }
}
