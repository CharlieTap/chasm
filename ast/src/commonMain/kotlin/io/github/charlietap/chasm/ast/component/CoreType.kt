package io.github.charlietap.chasm.ast.component

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.ModuleTagType
import io.github.charlietap.chasm.ast.value.NameValue
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.Rejection
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.ast.module.Index.TypeIndex as ModuleTypeIndex

@InternalChasmApi
sealed interface CoreTypeDefinition {

    sealed interface DefinedType : CoreTypeDefinition {

        data class Canonical(val id: Int) : DefinedType

        data class Rejected(val reason: Rejection) : DefinedType

        data object Empty : DefinedType
    }

    data class ModuleType(val declarations: List<CoreModuleDeclaration>) : CoreTypeDefinition
}

@InternalChasmApi
sealed interface CoreModuleDeclaration {

    data class Type(val type: CoreTypeDefinition) : CoreModuleDeclaration

    data class Import(
        val moduleName: NameValue,
        val entityName: NameValue,
        val descriptor: CoreExternalType,
    ) : CoreModuleDeclaration

    data class Export(
        val name: NameValue,
        val descriptor: CoreExternalType,
    ) : CoreModuleDeclaration

    data class OuterAlias(
        val count: UInt,
        val typeIndex: ModuleTypeIndex,
    ) : CoreModuleDeclaration
}

@InternalChasmApi
sealed interface CoreExternalType {

    data class Function(val typeIndex: ModuleTypeIndex) : CoreExternalType

    data class Table(val type: CanonicalTableType) : CoreExternalType

    data class Memory(val type: MemoryType) : CoreExternalType

    data class Global(val type: TypeWord) : CoreExternalType

    data class Tag(val type: ModuleTagType) : CoreExternalType
}
