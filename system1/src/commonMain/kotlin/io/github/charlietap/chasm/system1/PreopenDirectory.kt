package io.github.charlietap.chasm.system1

public data class PreopenDirectory(
    public val hostPath: String,
    public val guestPath: String = "/",
    public val readOnly: Boolean = false,
)
