package io.github.charlietap.chasm.compiler.backend.analysis

import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.ast.module.toInt
import java.security.MessageDigest

internal object ModuleLayout {

    fun hash(module: Module): String {

        val types = module.types
        val text = buildString {
            append("types ").append(types.ids().joinToString(",")).append(' ')
            append(types.table.toInts().joinToString(",")).append('\n')
            module.imports.forEach { import ->
                append("import ").append(import.moduleName.name).append(' ').append(import.entityName.name).append(' ')
                when (val descriptor = import.descriptor) {
                    is Import.Descriptor.Function -> append("func ").append(descriptor.typeIndex.toInt())
                    is Import.Descriptor.Table -> append("table ").append(descriptor.type.referenceType.bits)
                    is Import.Descriptor.Memory -> append("memory")
                    is Import.Descriptor.Global -> append("global ").append(descriptor.type.bits)
                    is Import.Descriptor.Tag -> append("tag ").append(descriptor.type.typeIndex.toInt())
                }
                append('\n')
            }
            module.functions.forEach { function -> append("func ").append(function.typeIndex.toInt()).append('\n') }
            module.tables.forEach { table -> append("table ").append(table.type.referenceType.bits).append('\n') }
            module.tags.forEach { tag -> append("tag ").append(tag.type.typeIndex.toInt()).append('\n') }
            module.globals.forEach { global -> append("global ").append(global.type.bits).append('\n') }
            append("memories=").append(module.memories.size)
            append(" elements=").append(module.elementSegments.size).append(" data=").append(module.dataSegments.size)
        }

        return sha256(text.encodeToByteArray())
    }

    private fun sha256(
        bytes: ByteArray,
    ): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { "%02x".format(it) }
}
