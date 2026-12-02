package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow

internal class LocalKinds(
    private val flow: SlotKindFlow,
) {

    fun kind(slot: Int): Byte {

        val homes = flow.homeMask(slot)
        val long = homes and SlotKindFlow.homeBit(SlotKindFlow.LONG) != 0
        val int = homes and SlotKindFlow.homeBit(SlotKindFlow.INT) != 0
        val float = homes and SlotKindFlow.homeBit(SlotKindFlow.FLOAT) != 0
        val double = homes and SlotKindFlow.homeBit(SlotKindFlow.DOUBLE) != 0

        return when {
            !long && !double && int -> SlotKindFlow.INT
            !long && !double && float -> SlotKindFlow.FLOAT
            !long && !int && !float && double -> SlotKindFlow.DOUBLE
            else -> SlotKindFlow.LONG
        }
    }

    fun floatShadow(slot: Int): Boolean {
        return kind(slot) != SlotKindFlow.FLOAT && flow.homeMask(slot) and SlotKindFlow.homeBit(SlotKindFlow.FLOAT) != 0
    }

    fun doubleShadow(slot: Int): Boolean {
        return kind(slot) != SlotKindFlow.DOUBLE && flow.homeMask(slot) and SlotKindFlow.homeBit(SlotKindFlow.DOUBLE) != 0
    }
}
