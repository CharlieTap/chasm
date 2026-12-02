package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.jvm.size.BytecodeSizeCounter
import io.github.charlietap.chasm.compiler.backend.jvm.size.SizeCounter
import io.github.charlietap.chasm.config.CpuLimits
import io.github.charlietap.chasm.config.RuntimeConfig

@InternalChasmApi
data class JvmOptions(
    val entryClass: String = "chasm.aot.WasmModule",
    val runtime: RuntimeConfig = RuntimeConfig(),
    val memory: MemoryLowering = MemoryLowering.HELPERS,
    val splitInstructions: Int? = null,
    val overflowingChunks: Set<Int> = emptySet(),
    val sizeCounter: SizeCounter = BytecodeSizeCounter(),
    val target: ArtifactTarget = ArtifactTarget.HOTSPOT,
    val calledTypeEntryGroup: Int = CALLED_TYPE_ENTRY_GROUP,
) {
    val meterFuel: Boolean = runtime.limits.cpu is CpuLimits.Metered

    val interruptible: Boolean = runtime.interrupts

    val stacktraces: Boolean = runtime.stacktraces
}

@InternalChasmApi
enum class MemoryLowering {
    HELPERS,

    BYTE_BUFFER,

    UNSAFE,
}

internal const val CALLED_TYPE_ENTRY_GROUP = 24
