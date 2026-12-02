package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class ZeroSizeEstimator : SizeEstimator {

    override fun estimate(plan: FunctionPlan): SizeEstimate {
        return ZeroSizeEstimate(plan.function.instructions.size)
    }

    private class ZeroSizeEstimate(
        private val instructions: Int,
    ) : SizeEstimate {

        override val total: Int = 0

        override fun sizes(): MethodSizes {
            return MethodSizes(total = 0, before = IntArray(instructions + 1), inlineAccess = 0)
        }
    }
}
