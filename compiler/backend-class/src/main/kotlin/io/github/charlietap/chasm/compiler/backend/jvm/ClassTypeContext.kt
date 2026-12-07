package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ConstantExpressions
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructSizes
import io.github.charlietap.chasm.compiler.backend.jvm.abi.bindingClassDescriptor
import io.github.charlietap.chasm.compiler.backend.module.TypePlan

internal class ClassTypeContext(
    types: TypePlan,
    options: JvmOptions,
    val klaases: KlaasFactory,
) {

    val entryPath = options.entryClass.replace('.', '/')
    val names = GeneratedClassNames(entryPath)
    val bindingType = bindingClassDescriptor(entryPath)
    val declarations: ModuleIndexSpaces = types.spaces
    val storagePlans: StoragePlans = types.storage
    val structSizes: StructSizes = types.sizes
    val structLanes: StructLanes = types.lanes
    val constants: ConstantExpressions = types.constants
    val gcHeapLimit: Long? = options.runtime.limits.memory.gcHeap?.value
}
