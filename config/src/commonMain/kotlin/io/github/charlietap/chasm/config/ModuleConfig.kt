package io.github.charlietap.chasm.config

data class ModuleConfig(
    val profile: Profile = Profile.Default,
    val decodeNameSection: Boolean = false,
)
