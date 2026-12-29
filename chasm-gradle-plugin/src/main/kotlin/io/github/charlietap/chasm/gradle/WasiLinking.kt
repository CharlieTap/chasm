package io.github.charlietap.chasm.gradle

import java.io.Serializable

/** Controls who provides the `wasi_snapshot_preview1` functions a module imports. */
sealed interface WasiLinking : Serializable {

    /** The functions are ordinary imports, which the caller of the generated factory provides. */
    data object Disabled : WasiLinking

    /**
     * Chasm provides the functions, and the generated factory takes a `WasiConfig`.
     *
     * @property initialize runs the module's `_initialize` export when an instance is created.
     * @property generateExitCode adds an `exitCode` property to the generated interface.
     */
    data class Automatic(
        val initialize: Boolean = true,
        val generateExitCode: Boolean = false,
    ) : WasiLinking
}
