package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow

internal class RegisterHomes(
    val flow: SlotKindFlow,
    private val initialised: BooleanArray,
) {

    fun mask(slot: Int): Int {
        return flow.homeMask(slot)
    }

    fun pin(slot: Int): Byte {
        return flow.pin(slot)
    }

    fun reusableFor(initialised: BooleanArray): Boolean {
        return this.initialised.contentEquals(initialised)
    }
}
