package io.github.charlietap.chasm.compiler.backend.analysis

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirModule

@InternalChasmApi
class CallEffects(
    code: CirModule,
    declarations: ModuleIndexSpaces,
    summaries: List<FunctionSummary>,
) {
    val mayGrowMemory = BooleanArray(declarations.functionCount)
    val mayUnwind = BooleanArray(declarations.functionCount)
    val requestsTailCall = BooleanArray(declarations.functionCount)

    val hasTailCalls: Boolean

    val usesExceptions: Boolean = summaries.any { summary -> summary.effects.usesExceptions }

    init {
        mayGrowMemory.fill(true, 0, declarations.importedFunctionCount)
        mayUnwind.fill(true, 0, declarations.importedFunctionCount)

        var calls = 0
        for (summary in summaries) calls += summary.callees.size
        val callees = IntArray(calls)
        val callers = IntArray(calls)
        calls = 0

        summaries.forEachIndexed { function, summary ->
            val caller = code.functions[function].index.index
            if (summary.effects.requestsTailCall) requestsTailCall[caller] = true
            if (summary.effects.mayGrowMemory) mayGrowMemory[caller] = true
            if (summary.effects.mayUnwind) mayUnwind[caller] = true
            for (callee in summary.callees) {
                callees[calls] = callee
                callers[calls++] = caller
            }
        }

        val graph = PropagationGraph(declarations.functionCount, callees, callers)
        graph.spread(mayGrowMemory)
        graph.spread(mayUnwind)
        hasTailCalls = requestsTailCall.any { requests -> requests }
    }
}
