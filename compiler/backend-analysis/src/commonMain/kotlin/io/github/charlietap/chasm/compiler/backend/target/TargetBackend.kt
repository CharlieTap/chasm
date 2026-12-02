package io.github.charlietap.chasm.compiler.backend.target

import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiler.backend.module.CodeUnit
import io.github.charlietap.chasm.compiler.backend.module.EntryGroup
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.module.TypePlan
import io.github.charlietap.chasm.compiler.backend.shape.ChunkGroupBuilder
import io.github.charlietap.chasm.compiler.backend.shape.ChunkHelpers
import io.github.charlietap.chasm.compiler.backend.shape.ShapeLedger
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.shape.TargetProfile
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelismPolicy

@InternalChasmApi
interface UnitWriter<out F> {

    val chunkGroups: ChunkGroupBuilder<F>?

    fun write(unit: CodeUnit): UnitResult<F>
}

@InternalChasmApi
interface UnitWriters<out F> {

    fun create(): UnitWriter<F>
}

@InternalChasmApi
interface ModuleEmitter<F> {

    fun typeClasses(
        module: Module,
        types: TypePlan,
    ): Result<StagedCode<F>, EmissionFailure>

    fun signatures(plan: ModulePlan): Result<StagedCode<F>, EmissionFailure>

    fun entries(
        plan: ModulePlan,
        groups: List<EntryGroup>,
    ): Result<StagedCode<F>, EmissionFailure>

    suspend fun seal(
        plan: ModulePlan,
        typeClasses: StagedCode<F>,
        outcomes: FunctionOutcomes<F>,
        source: SourceFacts,
        executor: ParallelTaskExecutor,
    ): Result<SealedModule, EmissionFailure>
}

@InternalChasmApi
interface TargetBackend<F> {

    val profile: TargetProfile

    val parallelism: ParallelismPolicy

    val moduleEmitter: ModuleEmitter<F>

    fun unitWriters(
        plan: ModulePlan,
        signatures: StagedCode<F>,
        helpers: ChunkHelpers<F>,
        ledger: ShapeLedger,
    ): UnitWriters<F>
}
