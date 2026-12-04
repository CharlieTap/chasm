package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.compiled.format.ConstantProgram
import io.github.charlietap.chasm.compiled.format.HeapTypeEncoder
import io.github.charlietap.chasm.compiled.format.ProgramOpcode
import io.github.charlietap.chasm.declarations.ConstantExpression
import io.github.charlietap.chasm.declarations.ConstantInstruction

internal class ProgramPool(
    private val heapTypes: HeapTypeEncoder,
) {

    private val indices = LinkedHashMap<ConstantProgram, Int>()

    fun index(expression: ConstantExpression): Int {
        return indices.getOrPut(program(expression)) { indices.size }
    }

    fun programs(): List<ConstantProgram> {
        return indices.keys.toList()
    }

    private fun program(expression: ConstantExpression): ConstantProgram {

        val program = ProgramBuffer(expression.instructions.size * 2)

        expression.instructions.forEach { instruction ->
            when (instruction) {
                is ConstantInstruction.I32Const -> program.add(ProgramOpcode.I32_CONST, instruction.value.toLong())
                is ConstantInstruction.I64Const -> program.add(ProgramOpcode.I64_CONST, instruction.value)
                is ConstantInstruction.F32Const -> program.add(ProgramOpcode.F32_CONST, instruction.bits.toLong())
                is ConstantInstruction.F64Const -> program.add(ProgramOpcode.F64_CONST, instruction.bits)
                is ConstantInstruction.V128Const -> {
                    program.add(ProgramOpcode.V128_CONST_LOW, instruction.low)
                    program.add(ProgramOpcode.V128_CONST_HIGH, instruction.high)
                }
                ConstantInstruction.I32Add -> program.add(ProgramOpcode.I32_ADD, 0L)
                ConstantInstruction.I32Sub -> program.add(ProgramOpcode.I32_SUB, 0L)
                ConstantInstruction.I32Mul -> program.add(ProgramOpcode.I32_MUL, 0L)
                ConstantInstruction.I64Add -> program.add(ProgramOpcode.I64_ADD, 0L)
                ConstantInstruction.I64Sub -> program.add(ProgramOpcode.I64_SUB, 0L)
                ConstantInstruction.I64Mul -> program.add(ProgramOpcode.I64_MUL, 0L)
                is ConstantInstruction.GlobalGet -> program.add(ProgramOpcode.GLOBAL_GET, instruction.globalIdx.idx.toLong())
                is ConstantInstruction.RefNull -> program.add(ProgramOpcode.REF_NULL, heapTypes.encode(instruction.type))
                is ConstantInstruction.RefFunc -> program.add(ProgramOpcode.REF_FUNC, instruction.funcIdx.idx.toLong())
                is ConstantInstruction.StructNew -> program.add(ProgramOpcode.STRUCT_NEW, instruction.typeIndex.idx.toLong())
                is ConstantInstruction.StructNewDefault -> program.add(ProgramOpcode.STRUCT_NEW_DEFAULT, instruction.typeIndex.idx.toLong())
                is ConstantInstruction.ArrayNew -> program.add(ProgramOpcode.ARRAY_NEW, instruction.typeIndex.idx.toLong())
                is ConstantInstruction.ArrayNewDefault -> program.add(ProgramOpcode.ARRAY_NEW_DEFAULT, instruction.typeIndex.idx.toLong())
                is ConstantInstruction.ArrayNewFixed -> program.add(
                    ProgramOpcode.ARRAY_NEW_FIXED,
                    (instruction.typeIndex.idx.toLong() shl 32) or instruction.size.toLong(),
                )
                ConstantInstruction.RefI31 -> program.add(ProgramOpcode.REF_I31, 0L)
                ConstantInstruction.AnyConvertExtern -> program.add(ProgramOpcode.ANY_CONVERT_EXTERN, 0L)
                ConstantInstruction.ExternConvertAny -> program.add(ProgramOpcode.EXTERN_CONVERT_ANY, 0L)
            }
        }

        return program.toProgram()
    }

    private class ProgramBuffer(
        capacity: Int,
    ) {

        private val opcodes = ByteArray(capacity)
        private val operands = LongArray(capacity)
        private var size = 0

        fun add(
            opcode: Int,
            operand: Long,
        ) {
            opcodes[size] = opcode.toByte()
            operands[size] = operand
            size++
        }

        fun toProgram(): ConstantProgram {
            return ConstantProgram(opcodes.copyOf(size), operands.copyOf(size))
        }
    }
}
