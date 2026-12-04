package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.ast.module.Index
import io.github.charlietap.chasm.compiled.format.ConstantProgram
import io.github.charlietap.chasm.compiled.format.HeapTypeDecoder
import io.github.charlietap.chasm.compiled.format.MalformedModuleTableException
import io.github.charlietap.chasm.compiled.format.ProgramOpcode
import io.github.charlietap.chasm.declarations.ConstantExpression
import io.github.charlietap.chasm.declarations.ConstantInstruction
import io.github.charlietap.chasm.type.DefinedType

internal class ProgramDecoder(
    private val heapTypes: HeapTypeDecoder,
) {

    fun expression(
        program: ConstantProgram,
        types: List<DefinedType>,
    ): ConstantExpression {

        val instructions = ArrayList<ConstantInstruction>(program.opcodes.size)
        var index = 0

        while (index < program.opcodes.size) {
            val operand = program.operands[index]
            instructions += when (program.opcodes[index].toInt()) {
                ProgramOpcode.I32_CONST -> ConstantInstruction.I32Const(operand.toInt())
                ProgramOpcode.I64_CONST -> ConstantInstruction.I64Const(operand)
                ProgramOpcode.F32_CONST -> ConstantInstruction.F32Const(operand.toInt())
                ProgramOpcode.F64_CONST -> ConstantInstruction.F64Const(operand)
                ProgramOpcode.V128_CONST_LOW -> {
                    index++
                    if (index == program.opcodes.size || program.opcodes[index].toInt() != ProgramOpcode.V128_CONST_HIGH) {
                        throw MalformedModuleTableException("a v128 constant has no high half")
                    }
                    ConstantInstruction.V128Const(operand, program.operands[index])
                }
                ProgramOpcode.I32_ADD -> ConstantInstruction.I32Add
                ProgramOpcode.I32_SUB -> ConstantInstruction.I32Sub
                ProgramOpcode.I32_MUL -> ConstantInstruction.I32Mul
                ProgramOpcode.I64_ADD -> ConstantInstruction.I64Add
                ProgramOpcode.I64_SUB -> ConstantInstruction.I64Sub
                ProgramOpcode.I64_MUL -> ConstantInstruction.I64Mul
                ProgramOpcode.GLOBAL_GET -> ConstantInstruction.GlobalGet(Index.GlobalIndex(operand.toUInt()))
                ProgramOpcode.REF_NULL -> ConstantInstruction.RefNull(heapTypes.decode(operand, types))
                ProgramOpcode.REF_FUNC -> ConstantInstruction.RefFunc(Index.FunctionIndex(operand.toUInt()))
                ProgramOpcode.STRUCT_NEW -> ConstantInstruction.StructNew(Index.TypeIndex(operand.toUInt()))
                ProgramOpcode.STRUCT_NEW_DEFAULT -> ConstantInstruction.StructNewDefault(Index.TypeIndex(operand.toUInt()))
                ProgramOpcode.ARRAY_NEW -> ConstantInstruction.ArrayNew(Index.TypeIndex(operand.toUInt()))
                ProgramOpcode.ARRAY_NEW_DEFAULT -> ConstantInstruction.ArrayNewDefault(Index.TypeIndex(operand.toUInt()))
                ProgramOpcode.ARRAY_NEW_FIXED -> ConstantInstruction.ArrayNewFixed(
                    Index.TypeIndex((operand ushr 32).toUInt()),
                    operand.toUInt(),
                )
                ProgramOpcode.REF_I31 -> ConstantInstruction.RefI31
                ProgramOpcode.ANY_CONVERT_EXTERN -> ConstantInstruction.AnyConvertExtern
                ProgramOpcode.EXTERN_CONVERT_ANY -> ConstantInstruction.ExternConvertAny
                else -> throw MalformedModuleTableException("unknown program opcode ${program.opcodes[index]}")
            }
            index++
        }

        return ConstantExpression(instructions)
    }
}
