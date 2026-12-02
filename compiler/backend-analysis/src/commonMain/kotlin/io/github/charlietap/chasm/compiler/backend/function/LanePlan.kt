package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class LanePlan(
    val valueWords: Int,
)

@InternalChasmApi
class LanePlanner {

    fun plan(plan: FunctionPlan): LanePlan {

        if (!plan.calls.hasBridge) {
            return NO_BRIDGE_LANES
        }

        val forms = plan.table.forms
        var valueWords = 0
        for (position in plan.function.instructions.indices) {
            if (plan.calls.bridges(position)) {
                val call = forms.callSite(position) ?: continue
                valueWords = maxOf(valueWords, call.operands.values.size, call.type.results.types.size, 1)
            }
        }

        return LanePlan(valueWords)
    }

    private companion object {
        val NO_BRIDGE_LANES = LanePlan(0)
    }
}
