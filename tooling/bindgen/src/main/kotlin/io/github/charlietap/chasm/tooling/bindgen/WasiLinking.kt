package io.github.charlietap.chasm.tooling.bindgen

import java.io.Serializable

/** Controls automatic linking of WASI host functions. */
sealed interface WasiLinking : Serializable {
    /** Leaves WASI to the caller: a module's WASI imports become part of the generated `Imports`. */
    data object Disabled : WasiLinking

    /** Links the `wasi_snapshot_preview1` functions a module imports. */
    data class Automatic(
        val initialize: Boolean = true,
        val generateExitCode: Boolean = false,
    ) : WasiLinking
}
