package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.config.RuntimeConfig
import java.io.Serializable

/** The runtime targeted by generated module bindings. */
enum class CodegenRuntime {
    /**
     * Generates bindings against [io.github.charlietap.chasm.vm.WasmVirtualMachine].
     *
     * This is the default. It supports JVM, Android, Kotlin/Native,
     * Kotlin/JS, and Kotlin/Wasm JS, and allows applications to provide a
     * different virtual-machine implementation. That portability requires the
     * generated bindings to call through the VM abstraction.
     */
    PORTABLE_VM,

    /**
     * Generates bindings directly against Chasm's embedding API.
     *
     * This avoids the portable VM abstraction and accepts Chasm host functions
     * without wrapping them. It supports Chasm's JVM, Android, and
     * Kotlin/Native targets, but does not support Kotlin/JS or Kotlin/Wasm JS.
     */
    CHASM,
}

/** Controls automatic linking of WASI host functions. */
sealed interface WasiLinking : Serializable {
    /**
     *
     * Wasi Link is disabled the caller remains responsible for providing every module import.
     */
    data object Disabled : WasiLinking

    /**
     * Automatically links supported WASI imports required by the module.
     *
     * Currently, this links required `wasi_snapshot_preview1` imports through
     * the direct Chasm host-function API.
     *
     * This requires [CodegenRuntime.CHASM] and supports the same targets.
     */
    data class Automatic(
        val initialize: Boolean = true,
        val generateExitCode: Boolean = false,
    ) : WasiLinking
}

sealed interface ExecutionTier {

    val managed: Boolean

    class Interpreter : ExecutionTier {
        override val managed: Boolean = false
    }

    data class Compiled(
        val module: CompiledSource,
    ) : ExecutionTier {
        override val managed: Boolean = true
    }
}

sealed interface CompiledSource {

    data class Generated(
        val className: String,
    ) : CompiledSource

    class Loaded : CompiledSource
}

data class CodegenConfig(
    val generateTypesafeGlobalProperties: Boolean = false,
    val generateTypesafeMemoryProperties: Boolean = false,
    val generateSuspendingFactories: Boolean = false,
    val runtime: CodegenRuntime = CodegenRuntime.PORTABLE_VM,
    val wasi: WasiLinking = WasiLinking.Disabled,
    val executionTier: ExecutionTier = ExecutionTier.Interpreter(),
    val runtimeConfig: RuntimeConfig = RuntimeConfig(),
)

internal val CodegenConfig.usesStoreSettings: Boolean
    get() = runtimeConfig != RuntimeConfig()
