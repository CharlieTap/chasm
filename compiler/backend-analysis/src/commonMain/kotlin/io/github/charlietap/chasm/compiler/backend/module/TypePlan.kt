package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.declarations.BuilderCall
import io.github.charlietap.chasm.compiler.backend.analysis.declarations.DeclarationCallWriter
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ConstantExpressions
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.RttKeys
import io.github.charlietap.chasm.compiler.backend.analysis.gc.RttTests
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StorageFamily
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructLanes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StructSizes
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import java.io.ByteArrayOutputStream

@InternalChasmApi
class TypePlan(
    val spaces: ModuleIndexSpaces,
    val rttKeys: RttKeys,
    val storage: StoragePlans,
    val sizes: StructSizes,
    val lanes: StructLanes,
    val rttTests: RttTests,
    val referenceTests: ReferenceTests,
    val constants: ConstantExpressions,
    val declarations: DeclarationPlan,
)

@InternalChasmApi
class TypePlanner(
    private val storageFamily: StorageFamily,
    private val target: ArtifactTarget,
    private val declarations: DeclarationPlanner,
) {

    fun plan(
        module: Module,
        moduleDeclarations: ModuleDeclarations,
        spaces: ModuleIndexSpaces,
        referenceTests: ReferenceTests,
    ): TypePlan {

        val rttKeys = RttKeys(module.definedTypes)
        val storage = StoragePlans(module.definedTypes, rttKeys, storageFamily)
        val sizes = StructSizes(target)

        return TypePlan(
            spaces = spaces,
            rttKeys = rttKeys,
            storage = storage,
            sizes = sizes,
            lanes = StructLanes(storage, module.definedTypes, sizes),
            rttTests = RttTests(module.definedTypes),
            referenceTests = referenceTests,
            constants = ConstantExpressions(module),
            declarations = declarations.plan(moduleDeclarations, rttKeys),
        )
    }
}

@InternalChasmApi
class DeclarationPlan(
    val calls: List<BuilderCall>,
    val data: ByteArray?,
)

@InternalChasmApi
class DeclarationPlanner {

    fun plan(
        declarations: ModuleDeclarations,
        keys: RttKeys,
    ): DeclarationPlan {

        val payloads = ByteArrayOutputStream()
        val calls = DeclarationCallWriter(declarations, keys, payloads).write()
        val data = if (declarations.dataSegments.isNotEmpty()) payloads.toByteArray() else null

        return DeclarationPlan(calls, data)
    }
}
