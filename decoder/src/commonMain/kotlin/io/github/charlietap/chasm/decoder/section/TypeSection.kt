package io.github.charlietap.chasm.decoder.section

import io.github.charlietap.chasm.type.table.ModuleTypes

internal data class TypeSection(
    val types: ModuleTypes,
) : Section
