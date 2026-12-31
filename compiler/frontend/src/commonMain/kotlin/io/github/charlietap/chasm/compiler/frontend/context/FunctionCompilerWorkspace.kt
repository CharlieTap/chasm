package io.github.charlietap.chasm.compiler.frontend.context

import io.github.charlietap.chasm.ast.instruction.BlockType
import io.github.charlietap.chasm.compiler.frontend.IfChainTables
import io.github.charlietap.chasm.compiler.frontend.operand.Operand
import io.github.charlietap.chasm.compiler.frontend.program.ProgramBuilder
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.chasm.type.table.CanonicalResultType

internal class FunctionCompilerWorkspace {

    val program = ProgramBuilder()
    val operandPool = ObjectPool<Operand>()
    private var body = arrayOfNulls<Any?>(INITIAL_BODY_CAPACITY)

    fun body(
        instructions: List<Any?>,
    ): Array<Any?> {
        if (instructions.size > body.size) body = arrayOfNulls(maxOf(instructions.size, body.size * 2))
        val body = body
        for (index in instructions.indices) body[index] = instructions[index]
        return body
    }

    val ifChainTables = IfChainTables()

    val controlPool = ObjectPool<BlockContext>()
    private var functionTypes = arrayOfNulls<CanonicalFunctionType>(0)

    fun blockType(
        compiler: CompilerContext,
        type: BlockType,
    ): CanonicalFunctionType {
        return when (type) {
            is BlockType.Empty -> EMPTY_BLOCK
            is BlockType.SignedTypeIndex -> functionType(compiler, compiler.moduleTypes.id(type.typeIndex))
            is BlockType.ValType -> CanonicalFunctionType(CanonicalResultType.Empty, CanonicalResultType(type.valueType))
        }
    }

    fun functionType(
        compiler: CompilerContext,
        id: Int,
    ): CanonicalFunctionType {

        if (functionTypes.size < compiler.types.size) {
            functionTypes = arrayOfNulls(compiler.types.size)
        }

        val known = functionTypes[id]
        if (known != null) {
            return known
        }

        val functionType = compiler.types.functionType(id)
        functionTypes[id] = functionType

        return functionType
    }

    private companion object {
        const val INITIAL_BODY_CAPACITY = 256
        val EMPTY_BLOCK = CanonicalFunctionType(CanonicalResultType.Empty, CanonicalResultType.Empty)
    }
}
