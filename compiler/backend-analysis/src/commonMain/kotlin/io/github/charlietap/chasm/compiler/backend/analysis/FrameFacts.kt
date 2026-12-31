package io.github.charlietap.chasm.compiler.backend.analysis

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.analysis.ext.localInitialValue
import io.github.charlietap.chasm.compiler.backend.analysis.form.InstructionForms
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.chasm.type.table.TypeWord

@InternalChasmApi
class FrameFacts(
    val type: CanonicalFunctionType,
    val frameSlots: Int,
    private val localTypes: IntArray,
    val firstTemporary: Int,
    val initialValues: LongArray,
) {

    fun localType(slot: Int): TypeWord {
        return TypeWord(localTypes[slot])
    }
}

@InternalChasmApi
fun frameFacts(
    forms: InstructionForms,
): FrameFacts {
    val function = forms.function
    val type = forms.declarations.functionType(function.type)
    val frame = function.frame
    val frameSlots = maxOf(frame.frameSlots, resultSlotsNeeded(forms))
    val firstLocal = frame.activationHeaderSlot + 1
    val localTypes = IntArray(frameSlots)
    frame.locals.forEachIndexed { index, local -> localTypes[firstLocal + index] = local.bits }
    val initialValues = LongArray(frameSlots)
    frame.locals.indices.forEach { index -> initialValues[firstLocal + index] = frame.localInitialValue(index) }
    return FrameFacts(type, frameSlots, localTypes, firstLocal + frame.locals.size, initialValues)
}

private fun resultSlotsNeeded(
    forms: InstructionForms,
): Int {
    var needed = 0
    for (position in 0 until forms.size) {
        val call = forms.callSite(position) ?: continue
        needed = maxOf(needed, call.resultBase + call.type.results.size)
    }
    return needed
}
