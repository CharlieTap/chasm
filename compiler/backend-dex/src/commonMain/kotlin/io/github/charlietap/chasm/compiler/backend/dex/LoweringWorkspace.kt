package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiler.backend.function.FunctionWorkspace

internal class LoweringWorkspace {

    val function = FunctionWorkspace()

    private var estimatePrefix = LongArray(0)

    fun estimatePrefix(size: Int): LongArray {
        if (estimatePrefix.size < size || estimatePrefix.size > maxOf(size * RETAINED_GROWTH, RETAINED_CAPACITY)) {
            estimatePrefix = LongArray(size)
        }
        return estimatePrefix
    }

    private companion object {
        const val RETAINED_GROWTH = 4
        const val RETAINED_CAPACITY = 16_384
    }
}
