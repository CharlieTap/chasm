package io.github.charlietap.chasm.validator.context

import io.github.charlietap.chasm.stack.Stack
import io.github.charlietap.chasm.stack.stackOf
import io.github.charlietap.chasm.validator.type.CanonicalResultType
import io.github.charlietap.chasm.validator.type.LocalType

internal interface FunctionContext {
    var locals: MutableList<LocalType>
    val localChanges: MutableList<Int>
    var labels: Stack<Label>
    var result: CanonicalResultType?
    val operands: OperandStack
}

internal data class FunctionContextImpl(
    override var locals: MutableList<LocalType> = [],
    override val localChanges: MutableList<Int> = [],
    override var labels: Stack<Label> = stackOf(),
    override var result: CanonicalResultType? = null,
    override val operands: OperandStack = OperandStack(),
) : FunctionContext
