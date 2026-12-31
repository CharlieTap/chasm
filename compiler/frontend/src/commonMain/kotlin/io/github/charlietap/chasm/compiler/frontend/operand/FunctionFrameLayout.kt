package io.github.charlietap.chasm.compiler.frontend.operand

import io.github.charlietap.chasm.ast.module.Local
import io.github.charlietap.chasm.compiler.frontend.emptyIntArray
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.chasm.type.table.CanonicalResultType
import io.github.charlietap.chasm.type.table.TypeWord

internal class FunctionFrameLayout(
    functionType: CanonicalFunctionType,
    private val definedLocals: List<Local>,
    private val definedLocalStorage: DefinedLocalStorage,
) {

    val parameterTypes: CanonicalResultType = functionType.parameters
    val resultTypes: CanonicalResultType = functionType.results
    val localCount: Int = parameterTypes.size + definedLocals.size
    val interfaceSlotCount: Int = maxOf(parameterTypes.size, resultTypes.size)
    val activationHeaderSlot: Int = interfaceSlotCount
    val definedLocalSlotBase: Int = activationHeaderSlot + 1
    val temporarySlotBase: Int = definedLocalSlotBase + definedLocalStorage.slotCount
    val returnSlots: IntArray = if (resultTypes.size == 0) emptyIntArray else IntArray(resultTypes.size) { it }

    fun localTypes(): List<TypeWord> = definedLocalStorage.types()

    fun initialisedLocalCount(): Int = definedLocalStorage.initialisedCount()

    fun localType(index: Int): TypeWord = if (index < parameterTypes.size) {
        parameterTypes[index]
    } else {
        definedLocals[index - parameterTypes.size].type
    }

    fun localSlot(index: Int): Int = if (index < parameterTypes.size) {
        index
    } else {
        definedLocalSlotBase + definedLocalStorage.slot(index - parameterTypes.size)
    }
}
