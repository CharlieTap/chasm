package io.github.charlietap.chasm.decoder.fixture

import io.github.charlietap.chasm.decoder.section.TypeSection
import io.github.charlietap.chasm.fixture.type.table.types
import io.github.charlietap.chasm.type.table.ModuleTypes

internal fun typeSection(
    types: ModuleTypes = ModuleTypes.Empty,
) = TypeSection(
    types = types,
)
