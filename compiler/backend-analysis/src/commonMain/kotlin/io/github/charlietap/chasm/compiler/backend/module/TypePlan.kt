package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ConstantExpressions
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.RttTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StorageFamily
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructSizes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.TypeNames
import io.github.charlietap.chasm.declarations.ModuleDeclarations

@InternalChasmApi
class TypePlan(
    val spaces: ModuleIndexSpaces,
    val names: TypeNames,
    val storage: StoragePlans,
    val sizes: StructSizes,
    val lanes: StructLanes,
    val rttTests: RttTests,
    val referenceTests: ReferenceTests,
    val constants: ConstantExpressions,
    val declarations: ModuleDeclarations,
)

@InternalChasmApi
class TypePlanner(
    private val storageFamily: StorageFamily,
    private val target: ArtifactTarget,
) {

    fun plan(
        module: Module,
        moduleDeclarations: ModuleDeclarations,
        spaces: ModuleIndexSpaces,
        referenceTests: ReferenceTests,
    ): TypePlan {

        val storage = StoragePlans(module.types, storageFamily)
        val sizes = StructSizes(target)

        return TypePlan(
            spaces = spaces,
            names = TypeNames(module.types.table),
            storage = storage,
            sizes = sizes,
            lanes = StructLanes(storage, module.types, sizes),
            rttTests = RttTests(module.types),
            referenceTests = referenceTests,
            constants = ConstantExpressions(module),
            declarations = moduleDeclarations,
        )
    }
}
