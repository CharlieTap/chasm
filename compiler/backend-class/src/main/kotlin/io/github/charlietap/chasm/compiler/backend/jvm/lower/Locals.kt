package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RTT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.descriptorWords
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import io.github.charlietap.klaas.FrameType
import io.github.charlietap.klaas.FrameTypes
import io.github.charlietap.klaas.LocalKind

internal interface LocalAssigner {

    fun assign(
        arguments: List<String>,
        slots: IntArray,
        memoryMode: MemoryMode,
        callLaneWords: Int,
    ): Locals
}

internal class FlowLocalAssigner(
    private val binding: String,
    private val kinds: LocalKinds,
    private val homes: SlotKindFlow,
    private val frameSlots: Int,
) : LocalAssigner {

    private val holdsObjects = (0 until frameSlots).any { slot -> homes.homeMask(slot) and OBJECT_HOME != 0 }

    override fun assign(
        arguments: List<String>,
        slots: IntArray,
        memoryMode: MemoryMode,
        callLaneWords: Int,
    ): Locals {
        return Locals(binding, arguments, kinds, homes, frameSlots, slots, memoryMode, callLaneWords, holdsObjects)
    }
}

private val OBJECT_HOME = SlotKindFlow.homeBit(SlotKindFlow.OBJECT)

internal class Locals(
    binding: String,
    arguments: List<String>,
    private val slotKinds: LocalKinds,
    homes: SlotKindFlow,
    frameSlots: Int,
    slots: IntArray,
    val memoryMode: MemoryMode,
    callLaneWords: Int,
    val holdsObjects: Boolean,
) {
    val argumentLocals = IntArray(arguments.size)

    private val slotLocals = IntArray(frameSlots) { -1 }

    private val objectLocals = IntArray(frameSlots) { -1 }

    private val floatShadows = IntArray(frameSlots) { -1 }
    private val doubleShadows = IntArray(frameSlots) { -1 }

    private val scratchLongs = IntArray(SCRATCH_LONGS) { UNALLOCATED }

    private val scratchArrays = HashMap<String, Int>()

    private var scratchIntLocal = UNALLOCATED
    private var scratchValueLocal = UNALLOCATED
    private var scratchValuesLocal = UNALLOCATED
    private var scratchReferencesLocal = UNALLOCATED
    private var scratchObjectLocal = UNALLOCATED
    private var scratchRttLocal = UNALLOCATED
    private var objectFrameLocal = UNALLOCATED
    private var exitPositionLocal = UNALLOCATED
    private var stackSavedLocal = UNALLOCATED

    private val descriptors = ArrayList<String>()

    private var scratchIndices = IntArray(SCRATCH_CAPACITY)

    private var scratchKinds = arrayOfNulls<LocalKind>(SCRATCH_CAPACITY)

    var scratchCount = 0
        private set

    private val frameTypes = FrameTypes()

    private var next = 0

    val frameArray: Int
    val frameSaved: Int
    val frameBase: Int

    val memoryBytes: Int
    val memoryBuffer: Int
    val memorySize: Int
    val unsafe: Int
    val byteArrayBase: Int

    val callLane: Int

    val size: Int get() = next

    val firstLocalAfterParameters: Int

    val upperBound: Int

    val heldSlots: IntArray = slots

    private fun local(
        descriptor: String,
        words: Int,
    ): Int {
        val index = next
        descriptors += descriptor
        next += words
        return index
    }

    private fun scratchLocal(
        descriptor: String,
        words: Int,
    ): Int {
        val index = local(descriptor, words)
        if (scratchCount == scratchIndices.size) {
            scratchIndices = scratchIndices.copyOf(scratchCount * 2)
            scratchKinds = scratchKinds.copyOf(scratchCount * 2)
        }
        scratchIndices[scratchCount] = index
        scratchKinds[scratchCount] = when (descriptor) {
            LONG -> LocalKind.Long
            INT -> LocalKind.Int
            else -> LocalKind.Reference
        }
        scratchCount++
        return index
    }

    init {
        local(binding, 1)
        local(CONTEXT_TYPE, 1)
        local(INT, 1)
        arguments.forEachIndexed { index, descriptor -> argumentLocals[index] = local(descriptor, descriptorWords(descriptor)) }
        firstLocalAfterParameters = next
        for (slot in slots) {
            val mask = homes.homeMask(slot)
            if (mask and OBJECT_HOME.inv() != 0 || mask == 0) {
                val kind = slotKinds.kind(slot)
                slotLocals[slot] = local(kindDescriptor(kind), if (kind == SlotKindFlow.LONG || kind == SlotKindFlow.DOUBLE) 2 else 1)
                if (slotKinds.floatShadow(slot)) floatShadows[slot] = local(FLOAT, 1)
                if (slotKinds.doubleShadow(slot)) doubleShadows[slot] = local(DOUBLE, 2)
            }
            if (mask and OBJECT_HOME != 0) {
                objectLocals[slot] = local(OBJECT_TYPE, 1)
            }
        }
        frameArray = local(LONG_ARRAY, 1)
        frameSaved = local(LONG, 2)
        frameBase = local(INT, 1)
        memoryBytes = if (memoryMode == MemoryMode.Unsafe) local(BYTE_ARRAY, 1) else -1
        memoryBuffer = if (memoryMode == MemoryMode.ByteBuffer) local(BYTE_BUFFER, 1) else -1
        memorySize = if (memoryMode != MemoryMode.Helper) local(INT, 1) else -1
        unsafe = if (memoryMode == MemoryMode.Unsafe) local(UNSAFE, 1) else -1
        byteArrayBase = if (memoryMode == MemoryMode.Unsafe) local(LONG, 2) else -1
        callLane = if (callLaneWords > 0) local(LONG_ARRAY, 1) else -1
        upperBound = next + SCRATCH_WORDS
    }

    fun frameTypes(emit: Emitter): FrameTypes {

        var live = 0
        var local = 0
        descriptors.forEachIndexed { entry, descriptor ->
            if (!emit.isDead(local)) {
                live = entry + 1
            }
            local += descriptorWords(descriptor)
        }

        frameTypes.clear()
        local = 0
        for (entry in 0 until live) {
            val descriptor = descriptors[entry]
            val words = descriptorWords(descriptor)
            if (emit.isDead(local)) {
                repeat(words) { frameTypes.add(FrameType.Top) }
            } else {
                frameTypes.add(frameType(descriptor, emit))
            }
            local += words
        }

        return frameTypes
    }

    fun scratchLong(index: Int): Int {
        if (scratchLongs[index] == UNALLOCATED) scratchLongs[index] = scratchLocal(LONG, 2)
        return scratchLongs[index]
    }

    val scratchInt: Int get() = scratchIntLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(INT, 1).also { local -> scratchIntLocal = local }

    val scratchValue: Int get() = scratchValueLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(INT, 1).also { local -> scratchValueLocal = local }

    val scratchValues: Int get() = scratchValuesLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(LONG_ARRAY, 1).also { local -> scratchValuesLocal = local }

    val scratchReferences: Int get() = scratchReferencesLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(OBJECT_ARRAY, 1).also { local -> scratchReferencesLocal = local }

    val scratchObject: Int get() = scratchObjectLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(OBJECT_TYPE, 1).also { local -> scratchObjectLocal = local }

    val scratchRtt: Int get() = scratchRttLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(RTT_TYPE, 1).also { local -> scratchRttLocal = local }

    val objectFrame: Int get() = objectFrameLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(OBJECT_ARRAY, 1).also { local -> objectFrameLocal = local }

    val exitPosition: Int get() = exitPositionLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(INT, 1).also { local -> exitPositionLocal = local }

    val stackSaved: Int get() = stackSavedLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(LONG, 2).also { local -> stackSavedLocal = local }

    fun scratchLocalAt(index: Int): Int {
        return scratchIndices[index]
    }

    fun scratchKindAt(index: Int): LocalKind {
        return checkNotNull(scratchKinds[index])
    }

    val parameterLocals: IntArray get() = argumentLocals

    fun slot(
        slot: Int,
    ): Int {
        val local = slotLocals[slot]
        check(local >= 0) { "slot $slot has no number local here" }
        return local
    }

    fun objectSlot(
        slot: Int,
    ): Int {
        val local = objectLocals[slot]
        check(local >= 0) { "slot $slot has no object local here" }
        return local
    }

    fun holdsNumber(slot: Int): Boolean {
        return slotLocals[slot] >= 0
    }

    fun holdsObject(slot: Int): Boolean {
        return objectLocals[slot] >= 0
    }

    fun kind(
        slot: Int,
    ): Byte = slotKinds.kind(slot)

    fun floatShadow(
        slot: Int,
    ): Int {
        return floatShadows[slot]
    }

    fun doubleShadow(
        slot: Int,
    ): Int {
        return doubleShadows[slot]
    }

    fun storageArrayScratch(
        descriptor: String,
    ): Int = scratchArrays.getOrPut(descriptor) { scratchLocal(descriptor, 1) }

    companion object {
        const val BINDING = 0
        const val CONTEXT = 1
        const val DEPTH = 2
        private const val SCRATCH_LONGS = 4
        private const val UNALLOCATED = -1
        private const val SCRATCH_WORDS = 25
        private const val SCRATCH_CAPACITY = 8
        private const val INT = "I"
        private const val LONG = "J"
        private const val FLOAT = "F"
        private const val DOUBLE = "D"
        private const val LONG_ARRAY = "[J"
        private const val BYTE_ARRAY = "[B"
        private const val OBJECT_ARRAY = "[Ljava/lang/Object;"
        private const val BYTE_BUFFER = "Ljava/nio/ByteBuffer;"
        private const val UNSAFE = "Lsun/misc/Unsafe;"

        private fun frameType(
            descriptor: String,
            emit: Emitter,
        ): FrameType = when (descriptor) {
            INT -> FrameType.Int
            LONG -> FrameType.Long
            FLOAT -> FrameType.Float
            DOUBLE -> FrameType.Double
            else -> emit.frameType(descriptor)
        }

        private fun kindDescriptor(
            kind: Byte,
        ): String = when (kind) {
            SlotKindFlow.INT -> INT
            SlotKindFlow.FLOAT -> FLOAT
            SlotKindFlow.DOUBLE -> DOUBLE
            else -> LONG
        }
    }
}
