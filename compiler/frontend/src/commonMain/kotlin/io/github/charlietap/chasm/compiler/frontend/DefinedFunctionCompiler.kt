package io.github.charlietap.chasm.compiler.frontend

import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.frontend.context.FunctionCompilerWorkspace
import io.github.charlietap.chasm.compiler.frontend.context.createCompilerContext

@InternalChasmApi
class DefinedFunctionCompiler(
    private val module: Module,
) {
    private val context = createCompilerContext(module, devirtualiseIndirectCalls = false)
    private val workspace = FunctionCompilerWorkspace()

    fun compile(
        definedFunctionIndex: Int,
        recordProvenance: Boolean = false,
    ): Result<CirFunction, CompilationError> =
        FunctionCompiler(context, module.functions[definedFunctionIndex], workspace, recordProvenance)
}
