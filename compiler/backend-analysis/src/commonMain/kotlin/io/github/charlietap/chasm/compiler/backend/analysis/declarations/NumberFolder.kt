package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.declarations.ConstantExpression
import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.declarations.GlobalDeclaration
import io.github.charlietap.chasm.type.Mutability
import io.github.charlietap.chasm.type.ValueType

internal class NumberFolder(
    private val globals: List<GlobalDeclaration>,
    private val importedGlobalCount: Int,
) {

    private val folds = Array<GlobalFold>(globals.size) { GlobalFold.Unvisited }

    fun fold(expression: ConstantExpression): Long? {

        val stack = LongArray(expression.instructions.size)
        var size = 0

        for (instruction in expression.instructions) {
            when (instruction) {
                is ConstantInstruction.I32Const -> stack[size++] = instruction.value.toLong()
                is ConstantInstruction.I64Const -> stack[size++] = instruction.value
                is ConstantInstruction.F32Const -> stack[size++] = instruction.bits.toLong()
                is ConstantInstruction.F64Const -> stack[size++] = instruction.bits
                ConstantInstruction.I32Add -> {
                    size--
                    stack[size - 1] = (stack[size - 1].toInt() + stack[size].toInt()).toLong()
                }
                ConstantInstruction.I32Sub -> {
                    size--
                    stack[size - 1] = (stack[size - 1].toInt() - stack[size].toInt()).toLong()
                }
                ConstantInstruction.I32Mul -> {
                    size--
                    stack[size - 1] = (stack[size - 1].toInt() * stack[size].toInt()).toLong()
                }
                ConstantInstruction.I64Add -> {
                    size--
                    stack[size - 1] = stack[size - 1] + stack[size]
                }
                ConstantInstruction.I64Sub -> {
                    size--
                    stack[size - 1] = stack[size - 1] - stack[size]
                }
                ConstantInstruction.I64Mul -> {
                    size--
                    stack[size - 1] = stack[size - 1] * stack[size]
                }
                is ConstantInstruction.GlobalGet -> {
                    stack[size++] = global(instruction.globalIdx.idx.toInt()) ?: return null
                }
                else -> return null
            }
        }

        return if (size == 1) stack[0] else null
    }

    private fun global(index: Int): Long? {

        val defined = index - importedGlobalCount
        if (defined < 0) {
            return null
        }

        if (folds[defined] == GlobalFold.Unvisited) {

            folds[defined] = GlobalFold.Unfoldable

            val global = globals[defined]
            val foldable = global.type.mutability == Mutability.Const && global.type.valueType is ValueType.Number
            val bits = if (foldable) {
                fold(global.initExpression)
            } else {
                null
            }

            if (bits != null) {
                folds[defined] = GlobalFold.Folded(bits)
            }
        }

        return when (val fold = folds[defined]) {
            is GlobalFold.Folded -> fold.bits
            GlobalFold.Unfoldable, GlobalFold.Unvisited -> null
        }
    }

    private sealed interface GlobalFold {

        data object Unvisited : GlobalFold

        data object Unfoldable : GlobalFold

        class Folded(
            val bits: Long,
        ) : GlobalFold
    }
}
