package io.github.charlietap.chasm.wasi

public data class WasiPreopen(
    public val hostPath: String,
    public val guestPath: String,
    public val readOnly: Boolean = false,
)
