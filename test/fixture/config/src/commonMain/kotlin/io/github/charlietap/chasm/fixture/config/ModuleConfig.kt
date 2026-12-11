package io.github.charlietap.chasm.fixture.config

import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.config.Profile

fun moduleConfig(
    profile: Profile = Profile.Default,
    decodeNameSection: Boolean = false,
) = ModuleConfig(
    profile = profile,
    decodeNameSection = decodeNameSection,
)
