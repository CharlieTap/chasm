package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.format.ExportRow
import io.github.charlietap.chasm.compiled.format.ImportRow
import io.github.charlietap.chasm.compiled.format.TypeSection
import io.github.charlietap.chasm.type.table.PublicTypes

internal class ModuleInterface(
    val types: TypeSection,
    val imports: List<ImportRow>,
    val exports: List<ExportRow>,
) {

    val publicTypes = PublicTypes(types.moduleTypes.table)
}
