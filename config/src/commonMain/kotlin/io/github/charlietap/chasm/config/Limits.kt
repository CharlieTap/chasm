package io.github.charlietap.chasm.config

data class Limits(
    val cpu: CpuLimits = CpuLimits.Unmetered,
    val memory: MemoryLimits = MemoryLimits(),
)

sealed interface CpuLimits {

    data object Unmetered : CpuLimits

    data class Metered(val fuel: Fuel) : CpuLimits
}

/**
 * @property gcHeap The most bytes of structs, arrays and exceptions a store may keep reachable.
 * The interpreter enforces it at every allocation. Compiled modules trap a single allocation
 * larger than it at once, and check what the store still reaches when a call returns to the host.
 */
data class MemoryLimits(
    val linearMemory: Bytes? = null,
    val gcHeap: Bytes? = null,
    val tables: Bytes? = null,
    val stack: Bytes? = null,
    val onGrowthFailure: GrowthFailureStrategy = GrowthFailureStrategy.Continue,
)

enum class GrowthFailureStrategy {
    Continue,
    Trap,
}
