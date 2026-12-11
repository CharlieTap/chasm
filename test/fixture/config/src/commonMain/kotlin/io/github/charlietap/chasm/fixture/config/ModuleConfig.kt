package io.github.charlietap.chasm.fixture.config

import io.github.charlietap.chasm.config.CustomSection
import io.github.charlietap.chasm.config.ModuleConfig

fun moduleConfig(
    decodedCustomSections: Set<CustomSection> = emptySet(),
) = ModuleConfig(
    decodedCustomSections = decodedCustomSections,
)
