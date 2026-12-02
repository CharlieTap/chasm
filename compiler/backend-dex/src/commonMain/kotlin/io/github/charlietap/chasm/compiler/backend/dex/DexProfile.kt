package io.github.charlietap.chasm.compiler.backend.dex

import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_FAMILY
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.compiler.backend.module.EntryGrouping
import io.github.charlietap.chasm.compiler.backend.module.EntryLimits
import io.github.charlietap.chasm.compiler.backend.module.FileLimits
import io.github.charlietap.chasm.compiler.backend.shape.BatchLimits
import io.github.charlietap.chasm.compiler.backend.shape.MethodLimits
import io.github.charlietap.chasm.compiler.backend.shape.TargetProfile

internal fun dexProfile(options: DexOptions): TargetProfile {
    return TargetProfile(
        target = ArtifactTarget.ART,
        referenceDescriptor = OBJECT_TYPE,
        storage = STORAGE_FAMILY,
        limits = DEX_METHOD_LIMITS,
        batches = BatchLimits(instructions = BATCH_INSTRUCTIONS, functions = BATCH_FUNCTIONS),
        files = DEX_FILE_LIMITS,
        binding = options.bindingLimits,
        entries = EntryLimits(grouping = EntryGrouping.Shape, calledTypeGroup = 0, residualGroup = ENTRY_GROUP_SIZE, referencedOnly = false),
        memory = memoryMode(options),
        elidesDeadRefresh = false,
    )
}

private fun memoryMode(options: DexOptions): MemoryMode {
    return when {
        !options.inlineMemory -> MemoryMode.Helper
        options.byteArrayBaseOffset != null -> MemoryMode.Unsafe
        else -> MemoryMode.ByteArray
    }
}

internal val DEX_METHOD_LIMITS = MethodLimits(
    method = 10_000,
    chunk = 7_500,
    chunkOverhead = 0,
    exactBand = 0,
    chunkInstructions = 3_000,
    chunkGroupInstructions = 3_000,
    chunkTableExits = 16,
    dispatcher = 10_000,
    homes = 16_383,
    frame = 65_535,
    guard = 20_000,
)

internal val DEX_FILE_LIMITS = FileLimits(work = 40_000, files = 8, singleFileWork = ANDROID_MINIMUM_PARALLEL_WORK)

internal val DEX_BINDING_LIMITS = BindingLimits(fieldsPerClass = 8_000, fieldsPerMethod = 200)

private const val BATCH_INSTRUCTIONS = 1_000

private const val BATCH_FUNCTIONS = 4_000

internal fun contiguousFiles(
    work: LongArray,
    limits: FileLimits,
): List<IntRange> {
    val batches = work.size
    if (batches == 0) return emptyList()
    val total = work.sum()
    val codeFiles = maxOf(1, limits.files - NON_CODE_FILES)
    val count = if (total <= limits.singleFileWork) 1 else ((total + limits.work - 1) / limits.work).coerceIn(1L, minOf(codeFiles, batches).toLong()).toInt()

    val files = ArrayList<IntRange>(count)
    var start = 0
    var cumulative = 0L
    for (batch in 0 until batches) {
        cumulative += work[batch]
        val remainingFiles = count - files.size - 1
        val remainingBatches = batches - batch - 1
        val boundary = total * (files.size + 1) / count
        if (remainingFiles > 0 && remainingBatches >= remainingFiles && (cumulative >= boundary || remainingBatches == remainingFiles)) {
            files += start..batch
            start = batch + 1
        }
    }
    files += start until batches
    return files
}

internal const val NON_CODE_FILES = 2

internal const val ENTRY_GROUP_SIZE = 64
