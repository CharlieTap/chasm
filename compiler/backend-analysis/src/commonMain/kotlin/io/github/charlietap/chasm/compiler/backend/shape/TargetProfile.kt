package io.github.charlietap.chasm.compiler.backend.shape

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StorageFamily
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.compiler.backend.module.EntryLimits
import io.github.charlietap.chasm.compiler.backend.module.FileLimits

@InternalChasmApi
class MethodLimits(
    val method: Int,
    val chunk: Int,
    val chunkOverhead: Int,
    val chunkInstructions: Int,
    val chunkGroupInstructions: Int,
    val chunkTableExits: Int,
    val dispatcher: Int,
    val homes: Int,
    val frame: Int,
    val guard: Int,
) {

    fun leavesByTable(
        targets: IntArray,
        inside: IntRange,
    ): Boolean {

        val cases = targets.size - 1

        return cases > LARGE_JUMP_TABLE || (0 until cases).count { index -> targets[index] !in inside } > chunkTableExits
    }
}

@InternalChasmApi
const val LARGE_JUMP_TABLE = 1_024

@InternalChasmApi
class BatchLimits(
    val instructions: Int,
    val functions: Int,
)

@InternalChasmApi
class TargetProfile(
    val target: ArtifactTarget,
    val referenceDescriptor: String,
    val storage: StorageFamily,
    val limits: MethodLimits,
    val batches: BatchLimits,
    val files: FileLimits?,
    val binding: BindingLimits,
    val entries: EntryLimits,
    val memory: MemoryMode,
    val elidesDeadRefresh: Boolean,
)
