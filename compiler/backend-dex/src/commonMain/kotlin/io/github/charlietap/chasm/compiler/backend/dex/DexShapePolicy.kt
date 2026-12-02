package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.MethodSizes
import io.github.charlietap.chasm.compiler.backend.shape.MethodLimits
import io.github.charlietap.chasm.compiler.backend.shape.Shape
import io.github.charlietap.chasm.compiler.backend.shape.ShapePolicy

internal class DexShapePolicy(
    private val limits: MethodLimits,
    private val forcedSplit: Boolean,
) : ShapePolicy {

    override fun attemptsWhole(plan: FunctionPlan): Boolean {

        if (forcedSplit || plan.function.instructions.size > WHOLE_FUNCTION_INSTRUCTIONS) {
            return false
        }

        return plan.estimate.total < limits.method * UNLIKELY_MULTIPLE
    }

    override fun shape(
        plan: FunctionPlan,
        sizes: MethodSizes,
    ): Shape {

        if (sizes.total <= limits.method) {
            return Shape.Whole
        }

        val accessesInline = plan.memory != MemoryMode.Helper && sizes.inlineAccess > 0

        return if (accessesInline) Shape.WholeWithHelperMemory else Shape.Split
    }

    private companion object {
        const val UNLIKELY_MULTIPLE = 2
        const val WHOLE_FUNCTION_INSTRUCTIONS = 3_000
    }
}
