package io.github.charlietap.chasm.config

data class ModuleConfig(
    val decodedCustomSections: Set<CustomSection> = emptySet(),
)
