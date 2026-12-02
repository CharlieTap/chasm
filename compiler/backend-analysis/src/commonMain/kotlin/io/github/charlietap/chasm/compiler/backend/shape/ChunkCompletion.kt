package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan

@InternalChasmApi
interface ChunkCompletion<F> {

    fun complete(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        emitter: FunctionEmitter<F>,
    ): FunctionOutcome
}

@InternalChasmApi
interface OfferedGroups<out F> {

    fun claim(): ChunkGroup?

    fun results(): List<GroupResult<F>>

    fun close()
}

@InternalChasmApi
interface ChunkHelpers<out F> {

    val buildsOnOtherWorkers: Boolean

    fun offer(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        groups: List<ChunkGroup>,
    ): OfferedGroups<F>
}

@InternalChasmApi
interface ChunkGroupBuilder<out F> {

    fun build(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        group: ChunkGroup,
    ): ChunkResult<F>
}

@InternalChasmApi
class NoChunkHelpers : ChunkHelpers<Nothing> {

    override val buildsOnOtherWorkers: Boolean = false

    override fun offer(
        plan: FunctionPlan,
        chunks: ChunkPlan,
        groups: List<ChunkGroup>,
    ): OfferedGroups<Nothing> {
        return OwnerClaimsAll(groups)
    }

    private class OwnerClaimsAll(
        private val groups: List<ChunkGroup>,
    ) : OfferedGroups<Nothing> {

        private var next = 0

        override fun claim(): ChunkGroup? {
            return groups.getOrNull(next++)
        }

        override fun results(): List<GroupResult<Nothing>> {
            return emptyList()
        }

        override fun close() {
            next = groups.size
        }
    }
}

@InternalChasmApi
class GroupResult<out F>(
    val group: ChunkGroup,
    val result: ChunkResult<F>,
)
