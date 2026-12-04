package io.github.charlietap.chasm.compiled.internal.instantiation

import io.github.charlietap.chasm.ast.value.NameValue
import io.github.charlietap.chasm.compiled.format.ExportRow
import io.github.charlietap.chasm.runtime.ext.addExport
import io.github.charlietap.chasm.runtime.instance.ExportInstance
import io.github.charlietap.chasm.runtime.instance.ExternalValue

internal class ExportAllocator {

    fun allocate(scope: InstantiationScope) {

        val instance = scope.instance

        scope.declared.exports.forEach { export ->
            val value = when (export) {
                is ExportRow.Function -> ExternalValue.Function(instance.functionAddresses[export.index])
                is ExportRow.Table -> ExternalValue.Table(instance.tableAddresses[export.index])
                is ExportRow.Memory -> ExternalValue.Memory(instance.memAddresses[export.index])
                is ExportRow.Global -> ExternalValue.Global(instance.globalAddresses[export.index])
                is ExportRow.Tag -> ExternalValue.Tag(instance.tagAddresses[export.index])
            }
            instance.addExport(ExportInstance(NameValue(export.name), value))
        }
    }
}
