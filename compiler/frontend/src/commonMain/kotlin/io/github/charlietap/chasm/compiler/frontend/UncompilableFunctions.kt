package io.github.charlietap.chasm.compiler.frontend

import com.github.michaelbull.result.onFailure
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiler.frontend.context.FunctionCompilerWorkspace
import io.github.charlietap.chasm.compiler.frontend.context.createCompilerContext

@InternalChasmApi
typealias UncompilableFunctions = (Module) -> Map<Int, CompilationError>

@InternalChasmApi
fun UncompilableFunctions(
    module: Module,
): Map<Int, CompilationError> = UncompilableFunctions(
    module = module,
    functionCompiler = ::FunctionCompiler,
)

internal inline fun UncompilableFunctions(
    module: Module,
    crossinline functionCompiler: FunctionCompiler,
): Map<Int, CompilationError> {
    val context = createCompilerContext(module, devirtualiseIndirectCalls = false)
    val workspace = FunctionCompilerWorkspace()
    val failures = LinkedHashMap<Int, CompilationError>()
    module.functions.forEach { function ->
        functionCompiler(context, function, workspace).onFailure { error -> failures[function.idx.idx.toInt()] = error }
    }
    return failures
}
