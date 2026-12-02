package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.cir.MemoryIndex
import io.github.charlietap.chasm.cir.TypeIndex
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummarizer
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.dex.abi.DexReferences
import io.github.charlietap.chasm.compiler.backend.dex.abi.FunctionSignature
import io.github.charlietap.chasm.compiler.backend.dex.abi.Invocation
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.shape.TargetProfile
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.parallel.availableParallelProcessors

internal class DexModuleContext(
    val plan: ModulePlan,
    val options: DexOptions,
    val profile: TargetProfile,
    val dexters: DexterFactory,
) {

    val spaces: ModuleIndexSpaces = plan.types.spaces
    val referenceDescriptor = profile.referenceDescriptor
    val gcHeapLimit: Long? = options.runtime.limits.memory.gcHeap?.value
    val entryPath = options.entryClass.replace('.', '/')
    val names: GeneratedClassNames = plan.classes.names
    val bindingType = names.rootBinding()
    val inlineMemory: MemoryIndex? = MemoryIndex(0).takeIf { options.inlineMemory && spaces.memoryCount == 1 }
    val functionCount = spaces.functionCount
    val batches: List<List<CirFunction>> = plan.classes.batches
    val functions: List<CirFunction> = batches.flatten()

    private val functionSignatures by lazy {
        Array(spaces.typeCount) { type ->
            val index = TypeIndex(type)
            if (spaces.isFunctionType(index)) FunctionSignature(spaces.functionType(index), referenceDescriptor) else null
        }
    }

    private val functionInvocations by lazy {
        val references = DexReferences()
        val invocations = arrayOfNulls<Invocation>(functionCount)
        for (function in functions) {
            invocations[function.index.index] = references.invocation(plan.classes.method(function.index))
        }
        invocations
    }

    fun functionSignature(index: TypeIndex): FunctionSignature {
        return checkNotNull(functionSignatures[index.index]) { "type ${index.index} is not a function type" }
    }

    fun functionInvocation(index: FunctionIndex): Invocation {
        return checkNotNull(functionInvocations[index.index]) { "function ${index.index} has no method" }
    }
}

internal class DexModuleContexts(
    private val options: DexOptions,
    private val profile: TargetProfile,
    val dexters: DexterFactory,
) {

    fun context(plan: ModulePlan): DexModuleContext {
        return DexModuleContext(plan, options, profile, dexters)
    }
}

internal fun dexModuleContext(
    module: Module,
    code: CirModule,
    options: DexOptions,
    declarations: ModuleDeclarations,
    processors: Int = availableParallelProcessors(),
): DexModuleContext {

    val backend = DexBackend(options)
    val spaces = ModuleIndexSpaces(module)
    val referenceTests = ReferenceTests(module.definedTypes)
    val summaries = code.functions.map(FunctionSummarizer(spaces, referenceTests)::summarize)
    val types = backend.typePlanner().plan(module, declarations, spaces, referenceTests)
    val plan = backend.linkPlanner(processors).link(types, code, summaries)

    return backend.context(plan)
}
