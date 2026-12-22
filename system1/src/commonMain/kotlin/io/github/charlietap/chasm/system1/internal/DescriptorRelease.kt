@file:OptIn(ExperimentalAtomicApi::class)

package io.github.charlietap.chasm.system1.internal

import kotlin.concurrent.atomics.AtomicBoolean
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal class DescriptorRelease(
    private val table: DescriptorTable,
) {

    private val released = AtomicBoolean(false)

    fun release() {
        if (released.compareAndSet(expectedValue = false, newValue = true)) {
            table.clear()
        }
    }
}
