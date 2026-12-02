package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.config.CpuLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.dexter.DexterOptions

@InternalChasmApi
data class DexOptions(
    val entryClass: String = "chasm.dex.WasmModule",
    val runtime: RuntimeConfig = RuntimeConfig(),
    val inlineMemory: Boolean = true,
    val byteArrayBaseOffset: Long? = null,
    val splitInstructions: Int? = null,
    val overflowingChunks: Set<Int> = emptySet(),
    val bindingLimits: BindingLimits = DEX_BINDING_LIMITS,
    val dexterLimits: DexterOptions.() -> Unit = {},
) {
    val meterFuel: Boolean = runtime.limits.cpu is CpuLimits.Metered

    val interruptible: Boolean = runtime.interrupts

    val stacktraces: Boolean = runtime.stacktraces
}
