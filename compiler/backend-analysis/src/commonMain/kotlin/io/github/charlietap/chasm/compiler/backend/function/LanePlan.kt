package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class LanePlan(
    val valueWords: Int,
)

@InternalChasmApi
class LanePlanner {

    fun plan(plan: FunctionPlan): LanePlan {

        val forms = plan.table.forms
        var valueWords = 0
        for (position in plan.function.instructions.indices) {
            val call = forms.callSite(position) ?: continue
            if (plan.calls.bridges(position)) {
                valueWords = maxOf(valueWords, call.operands.values.size, call.type.results.types.size, 1)
            }
        }

        return LanePlan(valueWords)
    }
}
