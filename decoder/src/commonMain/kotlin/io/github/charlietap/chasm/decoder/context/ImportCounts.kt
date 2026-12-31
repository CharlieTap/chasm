package io.github.charlietap.chasm.decoder.context

import io.github.charlietap.chasm.ast.module.Import

internal class ImportCounts(imports: List<Import>) {

    var globals = 0
        private set
    var memories = 0
        private set
    var tables = 0
        private set
    var tags = 0
        private set

    init {
        for (import in imports) {
            when (import.descriptor) {
                is Import.Descriptor.Function -> Unit
                is Import.Descriptor.Global -> globals++
                is Import.Descriptor.Memory -> memories++
                is Import.Descriptor.Table -> tables++
                is Import.Descriptor.Tag -> tags++
            }
        }
    }
}
