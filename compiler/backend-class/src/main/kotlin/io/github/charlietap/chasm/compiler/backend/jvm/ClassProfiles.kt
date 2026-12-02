package io.github.charlietap.chasm.compiler.backend.jvm

import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_FAMILY
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.jvm.size.SizeCounter
import io.github.charlietap.chasm.compiler.backend.module.BindingLimits
import io.github.charlietap.chasm.compiler.backend.module.EntryGrouping
import io.github.charlietap.chasm.compiler.backend.module.EntryLimits
import io.github.charlietap.chasm.compiler.backend.shape.BatchLimits
import io.github.charlietap.chasm.compiler.backend.shape.MethodLimits
import io.github.charlietap.chasm.compiler.backend.shape.TargetProfile

internal fun classProfile(options: JvmOptions): TargetProfile {
    return TargetProfile(
        target = options.target,
        referenceDescriptor = OBJECT_TYPE,
        storage = STORAGE_FAMILY,
        limits = methodLimits(options.sizeCounter),
        batches = BatchLimits(instructions = BATCH_INSTRUCTIONS, functions = BATCH_FUNCTIONS),
        files = null,
        binding = BindingLimits(fieldsPerClass = FIELDS_PER_CLASS, fieldsPerMethod = FIELDS_PER_METHOD),
        entries = EntryLimits(
            grouping = EntryGrouping.CalledTypes,
            calledTypeGroup = options.calledTypeEntryGroup,
            residualGroup = RESIDUAL_ENTRY_GROUP,
            referencedOnly = true,
        ),
        memory = memoryMode(options.memory),
        elidesDeadRefresh = true,
    )
}

private fun memoryMode(memory: MemoryLowering): MemoryMode {
    return when (memory) {
        MemoryLowering.HELPERS -> MemoryMode.Helper
        MemoryLowering.BYTE_BUFFER -> MemoryMode.ByteBuffer
        MemoryLowering.UNSAFE -> MemoryMode.Unsafe
    }
}

private fun methodLimits(sizeCounter: SizeCounter): MethodLimits {
    return MethodLimits(
        method = sizeCounter.limit,
        chunk = sizeCounter.limit,
        chunkOverhead = sizeCounter.chunkOverhead,
        exactBand = sizeCounter.limit / EXACT_BAND_DIVISOR,
        chunkInstructions = CHUNK_INSTRUCTIONS,
        chunkGroupInstructions = CHUNK_GROUP_INSTRUCTIONS,
        chunkTableExits = CHUNK_TABLE_EXITS,
        dispatcher = sizeCounter.dispatcherLimit,
        homes = MAX_LOCALS,
        frame = MAX_LOCALS,
        guard = Int.MAX_VALUE,
    )
}

private const val CHUNK_INSTRUCTIONS = 2_000

private const val EXACT_BAND_DIVISOR = 8

private const val CHUNK_GROUP_INSTRUCTIONS = 8_000

private const val CHUNK_TABLE_EXITS = 64

private const val MAX_LOCALS = 65_535

private const val BATCH_INSTRUCTIONS = 8_000

private const val BATCH_FUNCTIONS = 1_000

private const val FIELDS_PER_CLASS = 8_000

private const val FIELDS_PER_METHOD = 200

private const val RESIDUAL_ENTRY_GROUP = 256
