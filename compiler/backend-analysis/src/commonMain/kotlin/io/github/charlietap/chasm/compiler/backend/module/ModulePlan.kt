package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiler.backend.analysis.CallEffects
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummary
import io.github.charlietap.chasm.compiler.backend.analysis.bridgedFunctions
import io.github.charlietap.chasm.compiler.backend.analysis.referencedFunctions

@InternalChasmApi
class ModulePlan(
    val types: TypePlan,
    val summaries: List<FunctionSummary>,
    val effects: CallEffects,
    val binding: BindingPlan,
    val signatures: SignaturePlan,
    val entries: EntryPlan,
    val classes: ClassPlan,
) {

    fun summary(function: CirFunction): FunctionSummary {
        return summaries[function.index.index - types.spaces.importedFunctionCount]
    }
}

@InternalChasmApi
class LinkPlanner(
    private val signatures: SignaturePlanner,
    private val entries: EntryPlanner,
    private val classes: ClassPlanner,
    private val binding: BindingLimits,
) {

    fun link(
        types: TypePlan,
        code: CirModule,
        summaries: List<FunctionSummary>,
    ): ModulePlan {

        val spaces = types.spaces
        val signaturePlan = signatures.plan(spaces, summaries)
        val entryPlan = entries.plan(types, code, summaries, signaturePlan)

        return ModulePlan(
            types = types,
            summaries = summaries,
            effects = CallEffects(code, spaces, summaries),
            binding = BindingPlan(spaces, bridgedFunctions(spaces, summaries), referencedFunctions(spaces, summaries), binding),
            signatures = signaturePlan,
            entries = entryPlan,
            classes = classes.plan(code, spaces, entryPlan.tasks.size),
        )
    }
}
