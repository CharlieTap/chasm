package io.github.charlietap.chasm.wasi

public sealed interface WasiError {

    public data class PreopenUnavailable(
        public val preopen: WasiPreopen,
        public val message: String,
    ) : WasiError
}
