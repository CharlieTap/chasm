package io.github.charlietap.chasm.ast.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.value.NameValue
import io.github.charlietap.chasm.type.MemoryType
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.jvm.JvmInline

@InternalChasmApi
data class Import(
    val moduleName: NameValue,
    val entityName: NameValue,
    val descriptor: Descriptor,
) {
    sealed interface Descriptor {

        @JvmInline
        value class Function(val typeIndex: Index.TypeIndex) : Descriptor

        @JvmInline
        value class Table(val type: CanonicalTableType) : Descriptor

        @JvmInline
        value class Memory(val type: MemoryType) : Descriptor

        @JvmInline
        value class Global(val type: TypeWord) : Descriptor

        @JvmInline
        value class Tag(val type: ModuleTagType) : Descriptor
    }
}
