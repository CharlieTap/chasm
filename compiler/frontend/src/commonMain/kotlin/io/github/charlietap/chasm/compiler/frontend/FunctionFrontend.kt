package io.github.charlietap.chasm.compiler.frontend

import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.frontend.context.CompilerContext
import io.github.charlietap.chasm.compiler.frontend.context.FunctionCompilerWorkspace
import io.github.charlietap.chasm.compiler.frontend.context.createCompilerContext
import io.github.charlietap.chasm.declarations.ModuleTypeResolver
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.WorkBatches
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.chasm.parallel.workersForBatches

@InternalChasmApi
interface FunctionFrontend {

    fun compile(
        function: Int,
        workspace: FrontendWorkspace,
    ): Result<CirFunction, CompilationError>
}

@InternalChasmApi
class FrontendWorkspace {

    internal val workspace = FunctionCompilerWorkspace()
}

@InternalChasmApi
class FrontendBatches internal constructor(
    val batches: WorkBatches?,
    val workers: Int,
)

@InternalChasmApi
fun frontendBatches(module: Module): FrontendBatches {

    val policy = compilationParallelism()
    val selected = selectCompilationWorkers(module.functions, CompilationMode.AUTO, policy, availableParallelProcessors())
    if (selected <= 1) {
        return FrontendBatches(null, 1)
    }

    val batches = batchFunctions(module.functions)
    val workers = workersForBatches(selected, batches.count, policy)

    return if (workers <= 1) FrontendBatches(null, 1) else FrontendBatches(batches, workers)
}

@InternalChasmApi
suspend fun functionFrontend(
    module: Module,
    types: ModuleTypeResolver,
    executor: ParallelTaskExecutor,
    batches: FrontendBatches,
    devirtualiseIndirectCalls: Boolean,
    recordProvenance: Boolean,
): FunctionFrontend {

    val parallel = batches.batches
    val context = if (parallel == null || !devirtualiseIndirectCalls) {
        createCompilerContext(module, types, devirtualiseIndirectCalls)
    } else {
        createCompilerContext(module, types, parallelIndirectCallTargets(module, types, executor, batches.workers, parallel))
    }

    return ModuleFunctionFrontend(context, module, recordProvenance)
}

private class ModuleFunctionFrontend(
    private val context: CompilerContext,
    private val module: Module,
    private val recordProvenance: Boolean,
) : FunctionFrontend {

    override fun compile(
        function: Int,
        workspace: FrontendWorkspace,
    ): Result<CirFunction, CompilationError> {
        return FunctionCompiler(context, module.functions[function], workspace.workspace, recordProvenance)
    }
}
