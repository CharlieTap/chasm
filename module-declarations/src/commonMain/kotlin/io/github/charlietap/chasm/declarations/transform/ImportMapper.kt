package io.github.charlietap.chasm.declarations.transform

import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.toInt
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.embedding.shapes.ImportDefinition
import io.github.charlietap.chasm.host.ModuleIndex
import io.github.charlietap.chasm.type.ExternalType
import io.github.charlietap.chasm.type.TagType
import io.github.charlietap.chasm.type.table.PublicTypes

internal typealias ImportMapper = (ModuleDeclarations, PublicTypes, Import, ModuleIndex) -> ImportDefinition

internal fun ImportMapper(
    module: ModuleDeclarations,
    publicTypes: PublicTypes,
    input: Import,
    index: ModuleIndex,
): ImportDefinition {
    return when (val descriptor = input.descriptor) {
        is Import.Descriptor.Function -> {

            val typeId = module.types.id(descriptor.typeIndex.toInt())

            ImportDefinition(
                moduleName = input.moduleName.name,
                entityName = input.entityName.name,
                index = index,
                type = ExternalType.Function(publicTypes.definedType(typeId)),
            )
        }
        is Import.Descriptor.Global -> {
            ImportDefinition(
                moduleName = input.moduleName.name,
                entityName = input.entityName.name,
                index = index,
                type = ExternalType.Global(publicTypes.globalType(descriptor.type)),
            )
        }
        is Import.Descriptor.Memory -> {
            ImportDefinition(
                moduleName = input.moduleName.name,
                entityName = input.entityName.name,
                index = index,
                type = ExternalType.Memory(descriptor.type),
            )
        }
        is Import.Descriptor.Table -> {
            ImportDefinition(
                moduleName = input.moduleName.name,
                entityName = input.entityName.name,
                index = index,
                type = ExternalType.Table(publicTypes.tableType(descriptor.type)),
            )
        }
        is Import.Descriptor.Tag -> {
            val typeId = module.types.id(descriptor.type.typeIndex.toInt())
            ImportDefinition(
                moduleName = input.moduleName.name,
                entityName = input.entityName.name,
                index = index,
                type = ExternalType.Tag(TagType(descriptor.type.attribute, publicTypes.definedType(typeId))),
            )
        }
    }
}
