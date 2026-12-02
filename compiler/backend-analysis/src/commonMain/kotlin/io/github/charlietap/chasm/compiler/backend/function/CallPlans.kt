package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.cir.Instruction
import io.github.charlietap.chasm.cir.MemoryInstruction
import io.github.charlietap.chasm.cir.TypeIndex
import io.github.charlietap.chasm.compiler.backend.analysis.CallEffects
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable
import io.github.charlietap.chasm.compiler.backend.analysis.JumpTable
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.isSelfTailCall
import kotlin.jvm.JvmInline

@InternalChasmApi
enum class CallKind {
    None,
    Direct,
    TypedIndirect,
    TypedReference,
    Bridge,
    SelfRestart,
    PendingTail,
}

@InternalChasmApi
@JvmInline
value class CallAftermath(val bits: Int) {

    val refreshesMemory: Boolean get() = bits and REFRESH != 0

    val pollsUnwinding: Boolean get() = bits and UNWIND != 0

    val pollsTailCall: Boolean get() = bits and TAIL != 0

    companion object {
        const val REFRESH = 1
        const val UNWIND = 2
        const val TAIL = 4
    }
}

@InternalChasmApi
@JvmInline
value class SignatureId(val index: Int) {

    val exists: Boolean get() = index != NONE

    companion object {
        const val NONE = -1
    }
}

@InternalChasmApi
class SignatureIds(
    private val ids: IntArray,
) {

    fun of(type: TypeIndex): SignatureId {
        return SignatureId(ids[type.index])
    }
}

@InternalChasmApi
class CallPlans internal constructor(
    private val size: Int,
    private val kinds: ByteArray,
    private val aftermaths: ByteArray,
    private val callees: IntArray,
    private val signatures: IntArray,
    val hasBridge: Boolean,
) {

    fun kind(position: Int): CallKind {
        return CALL_KINDS[kinds[position].toInt()]
    }

    fun aftermath(position: Int): CallAftermath {
        return CallAftermath(aftermaths[position].toInt())
    }

    fun callee(position: Int): FunctionIndex {
        return FunctionIndex(callees[position])
    }

    fun signature(position: Int): SignatureId {
        return SignatureId(signatures[position])
    }

    fun bridges(position: Int): Boolean {
        return isBridge(kind(position))
    }

    fun any(kind: CallKind): Boolean {
        val ordinal = kind.ordinal.toByte()
        for (index in 0 until size) {
            if (kinds[index] == ordinal) {
                return true
            }
        }
        return false
    }
}

@InternalChasmApi
class CallPlanStorage {
    internal var kinds = ByteArray(0)
    internal var aftermaths = ByteArray(0)
    internal var callees = IntArray(0)
    internal var signatures = IntArray(0)
    private var viewNeeded = BooleanArray(0)

    internal fun viewNeeded(size: Int): BooleanArray {
        if (viewNeeded.size < size) {
            viewNeeded = BooleanArray(size)
        } else {
            viewNeeded.fill(false, 0, size)
        }

        return viewNeeded
    }
}

@InternalChasmApi
class CallPlanner(
    private val spaces: ModuleIndexSpaces,
    private val effects: CallEffects,
    private val signatures: SignatureIds,
    private val elidesDeadRefresh: Boolean,
) {

    fun plan(
        function: CirFunction,
        table: InstructionTable,
        storage: CallPlanStorage,
    ): CallPlans {

        val size = function.instructions.size
        if (storage.kinds.size < size) {
            storage.kinds = ByteArray(size)
            storage.aftermaths = ByteArray(size)
            storage.callees = IntArray(size)
            storage.signatures = IntArray(size)
        }
        val kinds = storage.kinds
        val aftermaths = storage.aftermaths
        val callees = storage.callees
        val signatureIds = storage.signatures

        var hasRefresh = false
        var hasMemoryInstruction = false
        var hasBridge = false
        for (position in 0 until size) {
            var kind = CallKind.None
            var aftermath = 0
            var callee = NO_CALLEE
            var signature = SignatureId.NONE
            when (val instruction = function.instructions[position]) {
                is MemoryInstruction -> {
                    hasMemoryInstruction = true
                }
                is ControlInstruction.Call -> {
                    callee = instruction.function.index
                    if (spaces.isImported(instruction.function)) {
                        kind = CallKind.Bridge
                        aftermath = BRIDGE_AFTERMATH
                    } else {
                        kind = CallKind.Direct
                        aftermath = directAftermath(callee)
                    }
                }
                is ControlInstruction.CallIndirectI -> {
                    signature = signatures.of(instruction.type).index
                    kind = if (signature == SignatureId.NONE) CallKind.Bridge else CallKind.TypedIndirect
                    aftermath = if (signature == SignatureId.NONE) BRIDGE_AFTERMATH else typedAftermath()
                }
                is ControlInstruction.CallIndirectS -> {
                    signature = signatures.of(instruction.type).index
                    kind = if (signature == SignatureId.NONE) CallKind.Bridge else CallKind.TypedIndirect
                    aftermath = if (signature == SignatureId.NONE) BRIDGE_AFTERMATH else typedAftermath()
                }
                is ControlInstruction.CallRefS -> {
                    signature = signatures.of(instruction.type).index
                    kind = if (signature == SignatureId.NONE) CallKind.Bridge else CallKind.TypedReference
                    aftermath = if (signature == SignatureId.NONE) BRIDGE_AFTERMATH else typedAftermath()
                }
                is ControlInstruction.ReturnCall -> {
                    callee = instruction.function.index
                    kind = if (instruction.isSelfTailCall(function, table.innermostRegion(position))) CallKind.SelfRestart else CallKind.PendingTail
                }
                is ControlInstruction.ReturnCallIndirectI, is ControlInstruction.ReturnCallIndirectS, is ControlInstruction.ReturnCallRefS -> {
                    kind = CallKind.PendingTail
                }
                else -> Unit
            }
            if (aftermath and CallAftermath.REFRESH != 0) {
                hasRefresh = true
            }
            if (isBridge(kind)) {
                hasBridge = true
            }
            kinds[position] = kind.ordinal.toByte()
            aftermaths[position] = aftermath.toByte()
            callees[position] = callee
            signatureIds[position] = signature
        }

        if (elidesDeadRefresh && hasRefresh) {
            if (hasMemoryInstruction) {
                elideDeadRefreshes(function, table, size, kinds, aftermaths, storage)
            } else {
                dropRefreshes(size, aftermaths)
            }
        }

        return CallPlans(size, kinds, aftermaths, callees, signatureIds, hasBridge)
    }

    private fun elideDeadRefreshes(
        function: CirFunction,
        table: InstructionTable,
        size: Int,
        kinds: ByteArray,
        aftermaths: ByteArray,
        storage: CallPlanStorage,
    ) {

        val instructions = function.instructions
        val jumps = table.jumps
        val handlers = handlerTargets(function)
        val viewNeeded = storage.viewNeeded(size)
        val settlesInOnePass = !flowsBackward(instructions, jumps, size, kinds, handlers)
        do {
            var changed = false
            for (position in size - 1 downTo 0) {
                val needed = when {
                    instructions[position] is MemoryInstruction -> true
                    aftermaths[position].toInt() and CallAftermath.REFRESH != 0 -> false
                    kinds[position] == SELF_RESTART -> viewNeeded[0]
                    handlers.isNotEmpty() && instructions[position].throwsLocally() -> {
                        handlers.any { target -> target < size && viewNeeded[target] }
                    }
                    else -> neededAfter(position, size, jumps, viewNeeded)
                }
                if (needed != viewNeeded[position]) {
                    viewNeeded[position] = needed
                    changed = true
                }
            }
        } while (changed && !settlesInOnePass)

        for (position in 0 until size) {
            val aftermath = aftermaths[position].toInt()
            if (aftermath and CallAftermath.REFRESH != 0 && !neededAfter(position, size, jumps, viewNeeded)) {
                aftermaths[position] = (aftermath and CallAftermath.REFRESH.inv()).toByte()
            }
        }
    }

    private fun handlerTargets(function: CirFunction): IntArray {

        val regions = function.exceptions?.regions.orEmpty()
        val targets = IntArray(regions.sumOf { region -> region.catches.size })
        var index = 0
        for (region in regions) {
            for (handler in region.catches) {
                targets[index++] = handler.target.index
            }
        }

        return targets
    }

    private fun flowsBackward(
        instructions: Array<Instruction>,
        jumps: JumpTable,
        size: Int,
        kinds: ByteArray,
        handlers: IntArray,
    ): Boolean {

        for (position in 0 until size) {
            if (kinds[position] == SELF_RESTART) {
                return true
            }
            for (edge in jumps.start[position] until jumps.end(position)) {
                if (jumps.targets[edge] <= position) {
                    return true
                }
            }
            if (handlers.isNotEmpty() && instructions[position].throwsLocally() && handlers.any { target -> target <= position }) {
                return true
            }
        }

        return false
    }

    private fun dropRefreshes(
        size: Int,
        aftermaths: ByteArray,
    ) {
        for (position in 0 until size) {
            aftermaths[position] = (aftermaths[position].toInt() and CallAftermath.REFRESH.inv()).toByte()
        }
    }

    private fun neededAfter(
        position: Int,
        size: Int,
        jumps: JumpTable,
        viewNeeded: BooleanArray,
    ): Boolean {

        if (jumps.fallsThrough[position] && position + 1 < size && viewNeeded[position + 1]) {
            return true
        }
        for (edge in jumps.start[position] until jumps.end(position)) {
            val target = jumps.targets[edge]
            if (target < size && viewNeeded[target]) {
                return true
            }
        }

        return false
    }

    private fun directAftermath(callee: Int): Int {

        var aftermath = 0
        if (effects.usesExceptions && effects.mayUnwind[callee]) {
            aftermath = aftermath or CallAftermath.UNWIND
        }
        if (effects.hasTailCalls && effects.requestsTailCall[callee]) {
            aftermath = aftermath or CallAftermath.TAIL
        }
        if (effects.mayGrowMemory[callee]) {
            aftermath = aftermath or CallAftermath.REFRESH
        }

        return aftermath
    }

    private fun typedAftermath(): Int {

        var aftermath = CallAftermath.REFRESH
        if (effects.usesExceptions) {
            aftermath = aftermath or CallAftermath.UNWIND
        }
        if (effects.hasTailCalls) {
            aftermath = aftermath or CallAftermath.TAIL
        }

        return aftermath
    }
}

private val CALL_KINDS = CallKind.entries.toTypedArray()

private const val NO_CALLEE = -1

private const val BRIDGE_AFTERMATH = CallAftermath.REFRESH or CallAftermath.UNWIND

private fun Instruction.throwsLocally(): Boolean {
    return this is ControlInstruction.Throw || this is ControlInstruction.ThrowRefS
}

private fun isBridge(kind: CallKind): Boolean {
    return kind == CallKind.Bridge || kind == CallKind.TypedIndirect || kind == CallKind.TypedReference
}

private val SELF_RESTART = CallKind.SelfRestart.ordinal.toByte()
