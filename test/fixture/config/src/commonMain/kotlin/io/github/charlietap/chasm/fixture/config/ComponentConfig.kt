package io.github.charlietap.chasm.fixture.config

import io.github.charlietap.chasm.config.ComponentConfig
import io.github.charlietap.chasm.config.ComponentFeature
import io.github.charlietap.chasm.config.CustomSection
import io.github.charlietap.chasm.config.ModuleConfig

fun componentConfig(
    moduleConfig: ModuleConfig = moduleConfig(),
    features: Set<ComponentFeature> = ComponentFeature.entries.toSet(),
    decodedCustomSections: Set<CustomSection> = emptySet(),
) = ComponentConfig(
    moduleConfig = moduleConfig,
    features = features,
    decodedCustomSections = decodedCustomSections,
)
