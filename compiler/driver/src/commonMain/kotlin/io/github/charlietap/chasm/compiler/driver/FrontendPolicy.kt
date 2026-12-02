package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.config.CpuLimits
import io.github.charlietap.chasm.config.RuntimeConfig

@InternalChasmApi
class FrontendPolicy(
    val devirtualiseIndirectCalls: Boolean,
    val recordProvenance: Boolean,
) {

    companion object {

        fun of(runtime: RuntimeConfig): FrontendPolicy {
            return FrontendPolicy(
                devirtualiseIndirectCalls = !runtime.stacktraces && runtime.limits.cpu !is CpuLimits.Metered && !runtime.interrupts,
                recordProvenance = runtime.stacktraces,
            )
        }
    }
}
