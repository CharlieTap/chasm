package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.CONTEXT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RTT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.descriptorWords
import io.github.charlietap.chasm.compiler.backend.abi.internalName
import io.github.charlietap.chasm.compiler.backend.function.MemoryMode
import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow
import org.objectweb.asm.Opcodes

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

    override fun assign(
        arguments: List<String>,
        slots: IntArray,
        memoryMode: MemoryMode,
        callLaneWords: Int,
    ): Locals {
        return Locals(binding, arguments, kinds, homes, frameSlots, slots, memoryMode, callLaneWords)
    }
}

internal class Locals(
    binding: String,
    arguments: List<String>,
    private val slotKinds: LocalKinds,
    homes: SlotKindFlow,
    frameSlots: Int,
    slots: IntArray,
    val memoryMode: MemoryMode,
    callLaneWords: Int,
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

    private val types = ArrayList<Any>()

    private val scratch = ArrayList<Int>()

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

    val frameTypes: Array<Any> get() = types.toTypedArray()

    val upperBound: Int

    val heldSlots: IntArray = slots

    val holdsObjects: Boolean = (0 until frameSlots).any { slot -> homes.homeMask(slot) and OBJECT_HOME != 0 }

    private fun local(
        type: Any,
        words: Int,
    ): Int {
        val index = next
        types += type
        next += words
        return index
    }

    private fun scratchLocal(
        type: Any,
        words: Int,
    ): Int {
        val index = local(type, words)
        scratch += index
        return index
    }

    init {
        local(internalName(binding), 1)
        local(internalName(CONTEXT_TYPE), 1)
        local(Opcodes.INTEGER, 1)
        arguments.forEachIndexed { index, descriptor -> argumentLocals[index] = local(frameType(descriptor), descriptorWords(descriptor)) }
        firstLocalAfterParameters = next
        for (slot in slots) {
            val mask = homes.homeMask(slot)
            if (mask and OBJECT_HOME.inv() != 0 || mask == 0) {
                val kind = slotKinds.kind(slot)
                slotLocals[slot] = local(kindFrameType(kind), if (kind == SlotKindFlow.LONG || kind == SlotKindFlow.DOUBLE) 2 else 1)
                if (slotKinds.floatShadow(slot)) floatShadows[slot] = local(Opcodes.FLOAT, 1)
                if (slotKinds.doubleShadow(slot)) doubleShadows[slot] = local(Opcodes.DOUBLE, 2)
            }
            if (mask and OBJECT_HOME != 0) {
                objectLocals[slot] = local(internalName(OBJECT_TYPE), 1)
            }
        }
        frameArray = local("[J", 1)
        frameSaved = local(Opcodes.LONG, 2)
        frameBase = local(Opcodes.INTEGER, 1)
        memoryBytes = if (memoryMode == MemoryMode.Unsafe) local("[B", 1) else -1
        memoryBuffer = if (memoryMode == MemoryMode.ByteBuffer) local("java/nio/ByteBuffer", 1) else -1
        memorySize = if (memoryMode != MemoryMode.Helper) local(Opcodes.INTEGER, 1) else -1
        unsafe = if (memoryMode == MemoryMode.Unsafe) local("sun/misc/Unsafe", 1) else -1
        byteArrayBase = if (memoryMode == MemoryMode.Unsafe) local(Opcodes.LONG, 2) else -1
        callLane = if (callLaneWords > 0) local("[J", 1) else -1
        upperBound = next + SCRATCH_WORDS
    }

    fun scratchLong(index: Int): Int {
        if (scratchLongs[index] == UNALLOCATED) scratchLongs[index] = scratchLocal(Opcodes.LONG, 2)
        return scratchLongs[index]
    }

    val scratchInt: Int get() = scratchIntLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(Opcodes.INTEGER, 1).also { local -> scratchIntLocal = local }

    val scratchValue: Int get() = scratchValueLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(Opcodes.INTEGER, 1).also { local -> scratchValueLocal = local }

    val scratchValues: Int get() = scratchValuesLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal("[J", 1).also { local -> scratchValuesLocal = local }

    val scratchReferences: Int get() = scratchReferencesLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(OBJECT_ARRAY, 1).also { local -> scratchReferencesLocal = local }

    val scratchObject: Int get() = scratchObjectLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(internalName(OBJECT_TYPE), 1).also { local -> scratchObjectLocal = local }

    val scratchRtt: Int get() = scratchRttLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(internalName(RTT_TYPE), 1).also { local -> scratchRttLocal = local }

    val objectFrame: Int get() = objectFrameLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(OBJECT_ARRAY, 1).also { local -> objectFrameLocal = local }

    val exitPosition: Int get() = exitPositionLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(Opcodes.INTEGER, 1).also { local -> exitPositionLocal = local }

    val stackSaved: Int get() = stackSavedLocal.takeIf { local -> local != UNALLOCATED } ?: scratchLocal(Opcodes.LONG, 2).also { local -> stackSavedLocal = local }

    val scratchLocals: List<Int> get() = scratch

    fun type(local: Int): Any {
        var offset = 0
        for (type in types) {
            if (offset == local) return type
            offset += if (type == Opcodes.LONG || type == Opcodes.DOUBLE) 2 else 1
        }
        error("no local $local")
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
        private const val OBJECT_ARRAY = "[Ljava/lang/Object;"
        private val OBJECT_HOME = SlotKindFlow.homeBit(SlotKindFlow.OBJECT)

        private fun frameType(
            descriptor: String,
        ): Any = when (descriptor) {
            "I" -> Opcodes.INTEGER
            "J" -> Opcodes.LONG
            "F" -> Opcodes.FLOAT
            "D" -> Opcodes.DOUBLE
            else -> internalName(descriptor)
        }

        private fun kindFrameType(
            kind: Byte,
        ): Any = when (kind) {
            SlotKindFlow.INT -> Opcodes.INTEGER
            SlotKindFlow.FLOAT -> Opcodes.FLOAT
            SlotKindFlow.DOUBLE -> Opcodes.DOUBLE
            else -> Opcodes.LONG
        }
    }
}
