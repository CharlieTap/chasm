package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.compiled.format.ConstantProgram
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.declarations.ConstantExpression
import io.github.charlietap.chasm.declarations.ConstantInstruction

internal class ValueSourcePlanner(
    private val numbers: NumberFolder,
    private val programs: ProgramPool,
) {

    fun source(expression: ConstantExpression): ValueSource {

        val bits = numbers.fold(expression)
        if (bits != null) {
            return ValueSource.Bits(bits)
        }

        return when (val singleInstruction = expression.instructions.singleOrNull()) {
            is ConstantInstruction.RefFunc -> ValueSource.Function(singleInstruction.funcIdx.idx.toInt())
            is ConstantInstruction.GlobalGet -> ValueSource.Global(singleInstruction.globalIdx.idx.toInt())
            else -> ValueSource.Program(programs.index(expression))
        }
    }

    fun constant(expression: ConstantExpression): Long? {
        return numbers.fold(expression)
    }

    fun programs(): List<ConstantProgram> {
        return programs.programs()
    }
}
