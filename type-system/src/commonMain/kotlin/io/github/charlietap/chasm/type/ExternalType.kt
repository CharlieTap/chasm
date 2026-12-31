package io.github.charlietap.chasm.type

import io.github.charlietap.chasm.type.ext.asFunctionType
import kotlin.jvm.JvmInline

sealed interface ExternalType {

    @JvmInline
    value class Function(val definedType: DefinedType) : ExternalType {
        val functionType: FunctionType
            get() = definedType.subType.compositeType.asFunctionType()
    }

    @JvmInline
    value class Table(val tableType: TableType) : ExternalType

    @JvmInline
    value class Memory(val memoryType: MemoryType) : ExternalType

    @JvmInline
    value class Tag(val tagType: TagType) : ExternalType

    @JvmInline
    value class Global(val globalType: GlobalType) : ExternalType
}
