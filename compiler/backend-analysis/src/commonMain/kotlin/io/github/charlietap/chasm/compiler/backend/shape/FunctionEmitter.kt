package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.MethodSites
import io.github.charlietap.chasm.compiler.backend.function.MethodSizes
import io.github.charlietap.chasm.compiler.backend.module.EmissionFacts

@InternalChasmApi
interface EmittedMethod {

    val sizes: MethodSizes

    val sites: MethodSites

    fun keep(): MethodRef

    fun discard()
}

@InternalChasmApi
sealed interface WholeAttempt {

    class Emitted(
        val method: EmittedMethod,
    ) : WholeAttempt

    class Aborted(
        val measured: MethodSizes,
        val position: Int,
    ) : WholeAttempt

    class Refused(
        val reason: Refusal,
    ) : WholeAttempt

    class Rejected(
        val reason: String,
    ) : WholeAttempt
}

@InternalChasmApi
enum class Refusal {
    Homes,
    NotAttempted,
}

@InternalChasmApi
enum class Shape {
    Whole,
    WholeWithHelperMemory,
    Split,
}

@InternalChasmApi
sealed interface FunctionOutcome {

    class Emitted(
        val methods: List<MethodRef>,
        val sites: List<MethodSites>,
        val classes: List<String>,
        val groupFacts: List<EmissionFacts>,
    ) : FunctionOutcome

    class Rejected(
        val reason: String,
    ) : FunctionOutcome
}

@InternalChasmApi
class StagedClass(
    val internalName: String,
    val bytes: ByteArray,
)

@InternalChasmApi
class StagedResource(
    val path: String,
    val bytes: ByteArray,
)

@InternalChasmApi
class StagedCode<out F>(
    val generated: List<String>,
    val classes: List<StagedClass> = emptyList(),
    val fragments: List<F> = emptyList(),
    val dexFiles: List<ByteArray> = emptyList(),
    val resources: List<StagedResource> = emptyList(),
)

@InternalChasmApi
class CompletedChunk(
    val ordinal: Int,
    val method: MethodRef,
    val frameCost: Int,
    val sites: MethodSites,
    val dynamicExits: IntArray = NO_DYNAMIC_EXITS,
) {
    private companion object {
        val NO_DYNAMIC_EXITS = IntArray(0)
    }
}

@InternalChasmApi
class CutRequest(
    val chunk: PlannedChunk,
    val measured: Int,
)

@InternalChasmApi
sealed interface ChunkResult<out F> {

    class Emitted<out F>(
        val group: ChunkGroup,
        val completed: List<CompletedChunk>,
        val cuts: List<CutRequest>,
        val code: StagedCode<F>?,
        val facts: EmissionFacts?,
    ) : ChunkResult<F>

    class Rejected(
        val reason: String,
    ) : ChunkResult<Nothing>
}

@InternalChasmApi
sealed interface DispatcherResult {

    class Emitted(
        val method: MethodRef,
    ) : DispatcherResult

    class Rejected(
        val reason: String,
    ) : DispatcherResult
}

@InternalChasmApi
interface FunctionEmitter<F> {

    fun whole(
        plan: FunctionPlan,
        memory: MemoryMode,
    ): WholeAttempt

    fun chunks(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        group: ChunkGroup,
    ): ChunkResult<F>

    fun dispatcher(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        completed: List<CompletedChunk>,
        staged: List<StagedCode<F>>,
    ): DispatcherResult
}

@InternalChasmApi
interface ShapePolicy {

    fun attemptsWhole(plan: FunctionPlan): Boolean

    fun shape(
        plan: FunctionPlan,
        sizes: MethodSizes,
    ): Shape
}
