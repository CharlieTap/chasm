package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.compiler.backend.analysis.BasicBlocks
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable
import io.github.charlietap.chasm.compiler.backend.analysis.JumpTable
import io.github.charlietap.chasm.compiler.backend.analysis.SlotWriteTable
import io.github.charlietap.chasm.compiler.backend.analysis.basicBlocks
import io.github.charlietap.chasm.compiler.backend.analysis.clearBit
import io.github.charlietap.chasm.compiler.backend.analysis.form.AggregateForm
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.analysis.form.aggregateForm
import io.github.charlietap.chasm.compiler.backend.analysis.hasBit
import io.github.charlietap.chasm.compiler.backend.analysis.setBit

@InternalChasmApi
class AggregatePlans internal constructor(
    private val forms: Array<AggregateForm?>,
    private val nonNull: BooleanArray,
    private val inBounds: BooleanArray,
    private val types: ReceiverTypes,
) {

    fun form(position: Int): AggregateForm {
        return checkNotNull(forms[position]) { "instruction $position is not an aggregate instruction" }
    }

    fun receiverProvenNonNull(position: Int): Boolean {
        return nonNull[position]
    }

    fun indexProvenInBounds(position: Int): Boolean {
        return inBounds[position]
    }

    fun receiverTypeEstablished(position: Int): Boolean {
        return types.established(position)
    }

    internal val receiverTypesProven: Boolean
        get() = types.proven

    internal fun prepareForSharing() {
        types.prepareForSharing()
    }
}

internal interface ReceiverTypes {

    val proven: Boolean

    fun established(position: Int): Boolean

    fun prepareForSharing()
}

internal class UnprovenReceiverTypes : ReceiverTypes {

    override val proven: Boolean = false

    override fun established(position: Int): Boolean {
        return false
    }

    override fun prepareForSharing() {
    }
}

@InternalChasmApi
class AggregatePlanner(
    private val typeCells: Int = MAX_TYPE_CELLS,
) {

    fun plan(
        function: CirFunction,
        table: InstructionTable,
        slots: Int,
    ): AggregatePlans {

        val instructions = function.instructions
        val size = instructions.size
        val forms = arrayOfNulls<AggregateForm>(size)
        var any = false
        for (position in 0 until size) {
            val instruction = instructions[position]
            if (instruction is AggregateInstruction) {
                forms[position] = instruction.aggregateForm()
                any = true
            }
        }
        if (!any) {
            return AggregatePlans(forms, BooleanArray(size), BooleanArray(size), UnprovenReceiverTypes())
        }

        return AggregateProofs(function, table, forms, slots, typeCells).prove()
    }
}

private class AggregateProofs(
    private val function: CirFunction,
    private val table: InstructionTable,
    private val forms: Array<AggregateForm?>,
    private val slots: Int,
    private val typeCells: Int,
) {
    private val instructions = function.instructions
    private val size = instructions.size
    private val words = (slots + Long.SIZE_BITS - 1) / Long.SIZE_BITS
    private val jumps = table.jumps
    private val writes = table.writes
    private val blocks = proofBlocks()
    private val entries = arrayOfNulls<LongArray>(blocks.leaders.size)
    private val nonNull = BooleanArray(size)
    private val inBounds = BooleanArray(size)

    fun prove(): AggregatePlans {

        if (size == 0) {
            return AggregatePlans(forms, nonNull, inBounds, UnprovenReceiverTypes())
        }

        val handlers = handlerBlocks()
        val pending = ArrayDeque<Int>()
        entries[0] = LongArray(words)
        pending += 0
        for (block in handlers.indices) {
            if (handlers[block] && block != 0) {
                pending += block
            }
        }
        val state = LongArray(words)
        while (pending.isNotEmpty()) {
            val block = pending.removeFirst()
            checkNotNull(entries[block]).copyInto(state)
            val last = blocks.end(block) - 1
            for (position in blocks.leaders[block] until last) transfer(position, state)
            transfer(last, state)
            successors(last, state) { target, edgeState ->
                if (target < size) {
                    val destination = blocks.blockAt[target]
                    val incoming = if (handlers[destination]) LongArray(words) else edgeState
                    if (meet(destination, incoming)) {
                        pending += destination
                    }
                }
            }
        }

        for (block in blocks.leaders.indices) {
            val entry = entries[block] ?: continue
            entry.copyInto(state)
            val lengths = HashMap<Int, Long>()
            for (position in blocks.leaders[block] until blocks.end(block)) {
                record(position, state, lengths)
                transfer(position, state)
                trackLengths(position, lengths)
            }
        }

        return AggregatePlans(forms, nonNull, inBounds, ProvenReceiverTypes(forms, jumps, writes, blocks, handlers, typeCells))
    }

    private fun record(
        position: Int,
        state: LongArray,
        lengths: Map<Int, Long>,
    ) {

        val form = forms[position] ?: return
        val receiver = receiver(form)
        if (receiver >= 0 && state.hasBit(receiver)) {
            nonNull[position] = true
        }
        val index = when (form) {
            is AggregateForm.ArrayGet -> form.address to form.index
            is AggregateForm.ArraySet -> form.address to form.index
            else -> null
        } ?: return
        val immediate = index.second as? Operand.Immediate ?: return
        val length = lengths[index.first] ?: return
        if ((immediate.bits and UNSIGNED_MASK) < length) {
            inBounds[position] = true
        }
    }

    private fun transfer(
        position: Int,
        state: LongArray,
    ) {

        for (index in writes.start[position] until writes.end(position)) state.clearBit(writes.slots[index])

        val form = forms[position] ?: return
        val allocated = when (form) {
            is AggregateForm.StructNew -> form.destination
            is AggregateForm.ArrayNew -> form.destination
            is AggregateForm.ArrayNewFixed -> form.destination
            is AggregateForm.ArrayNewData -> form.destination
            is AggregateForm.ArrayNewElements -> form.destination
            is AggregateForm.RefI31 -> form.destination
            else -> -1
        }
        if (allocated >= 0) {
            state.setBit(allocated)
        }
        val dereferenced = receiver(form)
        if (dereferenced >= 0 && !writes.writesAt(position, dereferenced)) {
            state.setBit(dereferenced)
        }
    }

    private fun trackLengths(
        position: Int,
        lengths: MutableMap<Int, Long>,
    ) {

        for (index in writes.start[position] until writes.end(position)) lengths.remove(writes.slots[index])
        val (destination, length) = when (val form = forms[position]) {
            is AggregateForm.ArrayNew -> form.destination to (form.size as? Operand.Immediate)?.let { size -> size.bits and UNSIGNED_MASK }
            is AggregateForm.ArrayNewFixed -> form.destination to form.size.toLong()
            else -> return
        }
        if (length != null) {
            lengths[destination] = length
        }
    }

    private fun receiver(form: AggregateForm): Int {
        return when (form) {
            is AggregateForm.StructGet -> form.address
            is AggregateForm.StructSet -> form.address
            is AggregateForm.LocalSetStructGet -> form.source
            is AggregateForm.StructGetStructGet -> form.instruction.addressSlot
            is AggregateForm.ArrayGet -> form.address
            is AggregateForm.ArraySet -> form.address
            is AggregateForm.ArrayLen -> form.address
            is AggregateForm.I31Get -> form.value
            else -> -1
        }
    }

    private inline fun successors(
        position: Int,
        state: LongArray,
        visit: (target: Int, state: LongArray) -> Unit,
    ) {

        val instruction = instructions[position]
        if (jumps.fallsThrough[position]) {
            val fallthrough = state.copyOf()
            if (instruction is AdminInstruction.JumpOnNullS) {
                fallthrough.setBit(instruction.operandSlot)
            }
            visit(position + 1, fallthrough)
        }
        for (edge in jumps.start[position] until jumps.end(position)) {
            val taken = state.copyOf()
            if (instruction is AdminInstruction.JumpOnNonNullS) {
                taken.setBit(instruction.operandSlot)
            }
            visit(jumps.targets[edge], taken)
        }
    }

    private fun meet(
        block: Int,
        incoming: LongArray,
    ): Boolean {

        val existing = entries[block]
        if (existing == null) {
            entries[block] = incoming.copyOf()
            return true
        }

        var changed = false
        for (word in 0 until words) {
            val met = existing[word] and incoming[word]
            if (met != existing[word]) {
                existing[word] = met
                changed = true
            }
        }
        return changed
    }

    private fun proofBlocks(): BasicBlocks {

        if (function.exceptions?.regions.isNullOrEmpty()) {
            return table.blocks
        }

        return basicBlocks(leaders(), size)
    }

    private fun leaders(): BooleanArray {

        val isLeader = BooleanArray(size + 1)
        if (size > 0) {
            isLeader[0] = true
        }
        for (position in 0 until size) {
            for (edge in jumps.start[position] until jumps.end(position)) {
                val target = jumps.targets[edge]
                if (target < size) {
                    isLeader[target] = true
                }
            }
            if (position + 1 < size && (!jumps.fallsThrough[position] || jumps.end(position) > jumps.start[position])) {
                isLeader[position + 1] = true
            }
        }
        function.exceptions?.regions?.forEach { region ->
            region.catches.forEach { handler ->
                if (handler.target.index < size) {
                    isLeader[handler.target.index] = true
                }
            }
        }

        return isLeader
    }

    private fun handlerBlocks(): BooleanArray {

        val handlers = BooleanArray(blocks.leaders.size)
        function.exceptions?.regions?.forEach { region ->
            region.catches.forEach { handler ->
                if (handler.target.index < size) {
                    handlers[blocks.blockAt[handler.target.index]] = true
                    if (entries[blocks.blockAt[handler.target.index]] == null) {
                        entries[blocks.blockAt[handler.target.index]] = LongArray(words)
                    }
                }
            }
        }

        return handlers
    }
}

private class ProvenReceiverTypes(
    private val forms: Array<AggregateForm?>,
    private val jumps: JumpTable,
    private val writes: SlotWriteTable,
    private val blocks: BasicBlocks,
    private val handlers: BooleanArray,
    private val typeCells: Int,
) : ReceiverTypes {

    private val size = forms.size

    private var established: BooleanArray? = null

    override val proven: Boolean
        get() = established != null

    override fun established(position: Int): Boolean {
        val established = established ?: prove().also { proof -> established = proof }
        return established[position]
    }

    override fun prepareForSharing() {
        if (established == null) {
            established = prove()
        }
    }

    private fun prove(): BooleanArray {

        val established = BooleanArray(size)
        val candidates = candidateSlots()
        if (candidates.tracked == 0) {
            return established
        }

        val tracked = candidates.tracked
        val typeEntries = arrayOfNulls<IntArray>(blocks.leaders.size)
        val pending = ArrayDeque<Int>()
        typeEntries[0] = IntArray(tracked) { NO_TYPE }
        pending += 0
        for (block in handlers.indices) {
            if (handlers[block] && block != 0) {
                typeEntries[block] = IntArray(tracked) { NO_TYPE }
                pending += block
            }
        }

        val state = IntArray(tracked)
        val targets = ArrayList<Int>()
        while (pending.isNotEmpty()) {
            val block = pending.removeFirst()
            checkNotNull(typeEntries[block]).copyInto(state)
            val last = blocks.end(block) - 1
            for (position in blocks.leaders[block]..last) establishAt(position, state, candidates)
            targets.clear()
            if (jumps.fallsThrough[last]) targets += last + 1
            for (edge in jumps.start[last] until jumps.end(last)) targets += jumps.targets[edge]
            for (target in targets) {
                if (target >= size) continue
                val destination = blocks.blockAt[target]
                if (handlers[destination]) continue
                if (meetTypes(typeEntries, destination, state)) {
                    pending += destination
                }
            }
        }

        for (block in blocks.leaders.indices) {
            val entry = typeEntries[block] ?: continue
            entry.copyInto(state)
            for (position in blocks.leaders[block] until blocks.end(block)) {
                val receiver = typedReceiverSlot(forms[position])
                val index = if (receiver >= 0) candidates.index(receiver) else NOT_TRACKED
                if (index != NOT_TRACKED && state[index] == typedReceiverType(forms[position])) {
                    established[position] = true
                }
                establishAt(position, state, candidates)
            }
        }

        return established
    }

    private fun candidateSlots(): CandidateSlots {

        val limit = typeCells / maxOf(blocks.leaders.size, 1)
        val indices = HashMap<Int, Int>()
        for (position in 0 until size) {
            val receiver = typedReceiverSlot(forms[position])
            if (receiver >= 0 && receiver !in indices && indices.size < limit) {
                indices[receiver] = indices.size
            }
        }

        return CandidateSlots(indices)
    }

    private fun establishAt(
        position: Int,
        state: IntArray,
        candidates: CandidateSlots,
    ) {
        for (write in writes.start[position] until writes.end(position)) {
            val index = candidates.index(writes.slots[write])
            if (index != NOT_TRACKED) {
                state[index] = NO_TYPE
            }
        }
        val receiver = typedReceiverSlot(forms[position])
        if (receiver < 0) {
            return
        }
        val index = candidates.index(receiver)
        if (index != NOT_TRACKED && !writes.writesAt(position, receiver)) {
            state[index] = typedReceiverType(forms[position])
        }
    }

    private fun meetTypes(
        typeEntries: Array<IntArray?>,
        block: Int,
        incoming: IntArray,
    ): Boolean {

        val existing = typeEntries[block]
        if (existing == null) {
            typeEntries[block] = incoming.copyOf()
            return true
        }

        var changed = false
        for (index in existing.indices) {
            if (existing[index] != NO_TYPE && existing[index] != incoming[index]) {
                existing[index] = NO_TYPE
                changed = true
            }
        }
        return changed
    }
}

private class CandidateSlots(
    private val indices: Map<Int, Int>,
) {

    val tracked: Int
        get() = indices.size

    fun index(slot: Int): Int {
        return indices[slot] ?: NOT_TRACKED
    }
}

private fun typedReceiverSlot(form: AggregateForm?): Int {
    return when (form) {
        is AggregateForm.StructGet -> form.address
        is AggregateForm.StructSet -> form.address
        is AggregateForm.LocalSetStructGet -> form.source
        is AggregateForm.StructGetStructGet -> form.instruction.addressSlot
        else -> NOT_TRACKED
    }
}

private fun typedReceiverType(form: AggregateForm?): Int {
    return when (form) {
        is AggregateForm.StructGet -> form.type.index
        is AggregateForm.StructSet -> form.type.index
        is AggregateForm.LocalSetStructGet -> form.type.index
        is AggregateForm.StructGetStructGet -> form.instruction.firstType.index
        else -> NO_TYPE
    }
}

private fun SlotWriteTable.writesAt(
    position: Int,
    slot: Int,
): Boolean {
    for (index in start[position] until end(position)) {
        if (slots[index] == slot) {
            return true
        }
    }
    return false
}

private const val UNSIGNED_MASK = 0xFFFF_FFFFL

private const val NO_TYPE = -1

private const val NOT_TRACKED = -1

private const val MAX_TYPE_CELLS = 1 shl 18
