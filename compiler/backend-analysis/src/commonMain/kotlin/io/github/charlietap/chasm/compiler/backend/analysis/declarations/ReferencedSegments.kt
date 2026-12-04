package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ConstantExpressions
import io.github.charlietap.chasm.compiler.backend.module.BindingPlan
import io.github.charlietap.chasm.compiler.backend.module.UsedBindings
import java.util.BitSet

internal class ReferencedSegments(
    binding: BindingPlan,
    used: UsedBindings,
    constants: ConstantExpressions,
) {

    private val elements = BitSet()
    private val data = BitSet()

    init {

        used.ordinals().forEach { ordinal ->
            when (val resource = binding.resource(ordinal)) {
                is Resource.Element -> elements.set(resource.index)
                is Resource.ReferenceSegment -> elements.set(resource.index)
                is Resource.Data -> data.set(resource.index)
                else -> Unit
            }
        }

        constants.elements.forEach { element -> elements.set(element) }
    }

    fun referencesElement(segment: Int): Boolean {
        return elements.get(segment)
    }

    fun referencesData(segment: Int): Boolean {
        return data.get(segment)
    }
}
