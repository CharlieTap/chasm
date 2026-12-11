package io.github.charlietap.chasm.fixture.config

import io.github.charlietap.chasm.config.ModuleConfig

fun moduleConfig(
    decodeNameSection: Boolean = false,
) = ModuleConfig(
    decodeNameSection = decodeNameSection,
)
