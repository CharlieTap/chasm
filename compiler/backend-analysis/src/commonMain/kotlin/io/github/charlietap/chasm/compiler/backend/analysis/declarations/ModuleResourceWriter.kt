package io.github.charlietap.chasm.compiler.backend.analysis.declarations

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiled.format.ModuleResourceBytes
import io.github.charlietap.chasm.compiled.format.ModuleTableWriter
import io.github.charlietap.chasm.compiler.backend.module.BindingPlan
import io.github.charlietap.chasm.compiler.backend.module.TypePlan
import io.github.charlietap.chasm.compiler.backend.module.UsedBindings

@InternalChasmApi
class ModuleResourceWriter(
    private val writer: ModuleTableWriter,
) {

    fun write(
        types: TypePlan,
        binding: BindingPlan,
        used: UsedBindings,
    ): ModuleResourceBytes {

        val referenced = ReferencedSegments(binding, used, types.constants)
        val planned = moduleTablePlanner(types.declarations, types.rttKeys, types.lanes, referenced).plan()

        return writer.write(planned.content, planned.payload)
    }
}
