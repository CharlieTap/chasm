package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.Instruction
import io.github.charlietap.chasm.compiler.backend.analysis.BasicBlocks
import io.github.charlietap.chasm.compiler.backend.analysis.BlockWorklist
import io.github.charlietap.chasm.compiler.backend.analysis.FrameFacts
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable
import io.github.charlietap.chasm.compiler.backend.analysis.JumpTable
import io.github.charlietap.chasm.compiler.backend.analysis.SlotReadTable
import io.github.charlietap.chasm.compiler.backend.analysis.SlotWriteTable
import io.github.charlietap.chasm.compiler.backend.analysis.WriteKinds
import io.github.charlietap.chasm.type.ValueType

@InternalChasmApi
class SlotKindFlow internal constructor(
    private val blocks: BasicBlocks,
    private val blockStates: Array<ByteArray?>,
    private val writes: SlotWriteTable,
    private val writeSlots: IntArray,
    private val writeKinds: ByteArray,
    private val modes: ByteArray,
    private val homes: ByteArray,
    private val entry: ByteArray,
    private val initial: ByteArray,
    private val tracked: IntArray,
    private val dense: IntArray,
) {
    private val pins = ByteArray(homes.size)

    fun workingKinds(frameSlots: Int): ByteArray {
        return if (tracked.isEmpty()) initial else ByteArray(frameSlots).also(::initialKinds)
    }

    fun blockEnd(position: Int): Int {
        return if (position < blocks.blockAt.size) blocks.end(blocks.blockAt[position]) else position + 1
    }

    fun tracks(slot: Int): Boolean {
        return dense[slot] >= 0
    }

    fun kindOfWrite(index: Int): Byte {
        return writeKinds[index]
    }

    fun initialKinds(into: ByteArray) {
        initial.copyInto(into)
    }

    fun homeMask(slot: Int): Int {
        return homes[slot].toInt()
    }

    fun entryKind(slot: Int): Byte {
        return entry[slot]
    }

    fun pin(slot: Int): Byte {
        return pins[slot]
    }

    fun homes(
        slot: Int,
        kind: Byte,
    ): Int {

        if (kind == OBJECT) {
            return homeBit(OBJECT)
        }

        val pinned = pin(slot)
        if (pinned != UNDEFINED) {
            return if (definite(kind)) homeBit(pinned) else homeMask(slot)
        }

        return if (definite(kind)) homeBit(kind) else homeMask(slot)
    }

    internal fun pinConflicts(reads: () -> SlotReadTable) {

        pinConflictingWrites()

        if (blockStates.any { start -> start != null && hasUnpinnedConflict(start) }) {
            pinConflictingReads(reads())
        }
    }

    private fun pinConflictingWrites() {
        for (block in blocks.leaders.indices) {

            val start = blockStates[block] ?: continue
            if (start.none { kind -> kind >= CONFLICT_NARROW }) {
                continue
            }

            for (index in writes.start[blocks.leaders[block]] until writes.start[blocks.end(block)]) {
                pinSameWidth(writeSlots[index], writeKinds[index])
            }
        }
    }

    private fun pinConflictingReads(reads: SlotReadTable) {

        val state = initial.copyOf()
        for (block in blocks.leaders.indices) {

            val start = blockStates[block] ?: continue
            if (!hasUnpinnedConflict(start)) {
                continue
            }

            before(blocks.leaders[block], state)
            for (position in blocks.leaders[block] until blocks.end(block)) {
                if (reads.unknown?.get(position) == true) {
                    for (slot in tracked) {
                        pinSameWidth(slot, state[slot])
                    }
                }
                for (index in reads.start[position] until reads.end(position)) pinSameWidth(reads.slots[index], state[reads.slots[index]])
                advance(position, state)
            }
        }
    }

    private fun hasUnpinnedConflict(start: ByteArray): Boolean {
        return tracked.indices.any { index -> sameWidthConflict(start[index]) && pins[tracked[index]] == UNDEFINED }
    }

    private fun sameWidthConflict(kind: Byte): Boolean {
        return kind == CONFLICT_NARROW || kind == CONFLICT_WIDE
    }

    private fun pinSameWidth(
        slot: Int,
        kind: Byte,
    ) {

        if (!sameWidthConflict(kind) || pins[slot] != UNDEFINED) {
            return
        }

        val pinned = pinnedKind(homes[slot].toInt())
        pins[slot] = pinned
        homes[slot] = (homeBit(pinned) or (homes[slot].toInt() and homeBit(OBJECT))).toByte()
    }

    fun leader(position: Int): Boolean {
        return position >= blocks.blockAt.size || blocks.leaders[blocks.blockAt[position]] == position
    }

    fun reached(position: Int): Boolean {
        return position < blocks.blockAt.size && blockStates[blocks.blockAt[position]] != null
    }

    fun before(
        position: Int,
        state: ByteArray,
    ) {

        if (tracked.isEmpty()) {
            return
        }

        val start = if (position < blocks.blockAt.size) blockStates[blocks.blockAt[position]] else null
        if (start == null) {
            for (slot in tracked) state[slot] = UNDEFINED
            return
        }

        for (index in tracked.indices) state[tracked[index]] = start[index]
        for (earlier in blocks.leaders[blocks.blockAt[position]] until position) advance(earlier, state)
    }

    fun advance(
        position: Int,
        state: ByteArray,
    ) {

        if (tracked.isEmpty() || modes[position] == SlotWriteTable.CONDITIONAL) {
            return
        }

        for (index in writes.start[position] until writes.end(position)) {
            if (dense[writeSlots[index]] >= 0) {
                state[writeSlots[index]] = writeKinds[index]
            }
        }
    }

    fun written(
        position: Int,
        slot: Int,
    ): Byte {

        for (index in writes.end(position) - 1 downTo writes.start[position]) {
            if (writeSlots[index] == slot) {
                return writeKinds[index]
            }
        }

        return NONE
    }

    companion object {
        const val NONE: Byte = -1
        const val UNDEFINED: Byte = WriteKinds.COPIED
        const val LONG: Byte = WriteKinds.LONG
        const val INT: Byte = WriteKinds.INT
        const val FLOAT: Byte = WriteKinds.FLOAT
        const val DOUBLE: Byte = WriteKinds.DOUBLE
        const val OBJECT: Byte = WriteKinds.OBJECT
        const val ANY_NARROW: Byte = WriteKinds.NARROW_CONSTANT
        const val ANY_WIDE: Byte = WriteKinds.WIDE_CONSTANT
        const val CONFLICT_NARROW: Byte = 8
        const val CONFLICT_WIDE: Byte = 9
        const val CONFLICT: Byte = 10

        fun homeIndex(kind: Byte): Int {
            return kind - LONG
        }

        fun homeBit(kind: Byte): Int {
            return 1 shl homeIndex(kind)
        }

        fun pinnedKind(homes: Int): Byte {
            return if (homes and (homeBit(LONG) or homeBit(DOUBLE)) == 0) INT else LONG
        }

        fun definite(kind: Byte): Boolean {
            return kind in LONG..OBJECT
        }

        fun wide(kind: Byte): Boolean {
            return kind == LONG || kind == DOUBLE
        }

        fun kindOf(type: ValueType): Byte {
            return WriteKinds.kindOf(type, objectReferences = true)
        }
    }
}

@InternalChasmApi
fun interface SlotKindAnalyzer {

    fun analyze(
        function: CirFunction,
        table: InstructionTable,
        frame: FrameFacts,
        initialised: BooleanArray,
        edges: EdgeTransfers,
    ): SlotKindFlow
}

@InternalChasmApi
class DataflowSlotKindAnalyzer : SlotKindAnalyzer {
    override fun analyze(
        function: CirFunction,
        table: InstructionTable,
        frame: FrameFacts,
        initialised: BooleanArray,
        edges: EdgeTransfers,
    ): SlotKindFlow {

        val parameters = frame.type.params.types
        val frameSlots = frame.frameSlots
        val size = function.instructions.size
        val writes = table.writes

        val restarts = table.hasReturnCall && (0 until size).any(table::restartsFunction)
        val kinds = writes.kinds.copyOf(writes.count)
        val sources = if (restarts) writes.sources.copyOf(writes.count) else writes.sources
        if (restarts) {
            retypeRestarts(table, size, parameters, kinds, sources)
        }

        val blocks = table.blocks
        val entry = entryKinds(parameters, frameSlots, frame.initialValues, initialised, frame.localTypes)
        val hasCopies = hasCopy(sources, writes.count)
        val fixed = fixedKinds(table, parameters, frame.localTypes, entry, kinds, sources, hasCopies, edges)

        val dense = IntArray(frameSlots)
        var count = 0
        for (slot in 0 until frameSlots) dense[slot] = if (fixed[slot] == SlotKindFlow.CONFLICT) count++ else -1
        val tracked = IntArray(count)
        for (slot in 0 until frameSlots) {
            if (dense[slot] >= 0) {
                tracked[dense[slot]] = slot
            }
        }
        val initial = ByteArray(frameSlots) { slot -> if (SlotKindFlow.definite(fixed[slot])) fixed[slot] else entry[slot] }

        val dataflow = SlotKindDataflow(table, function, blocks, dense, count, kinds, sources, initial, edges)
        dataflow.solve(entry, tracked, hasCopies, table.hasSelect)
        val states = dataflow.states
        val homes = homeKinds(table, blocks, states, parameters, frame.localTypes, entry, kinds, edges)

        val conflicted = states.any { reached -> reached != null && reached.any { kind -> kind >= SlotKindFlow.CONFLICT_NARROW } }
        val flow = SlotKindFlow(
            blocks = blocks,
            blockStates = states,
            writes = writes,
            writeSlots = writes.slots,
            writeKinds = kinds,
            modes = writes.modes,
            homes = homes,
            entry = entry,
            initial = initial,
            tracked = tracked,
            dense = dense,
        )
        if (conflicted) {
            flow.pinConflicts { table.reads }
        }

        return flow
    }
}

private fun width(kind: Byte): Int {
    return when (kind) {
        SlotKindFlow.INT, SlotKindFlow.FLOAT, SlotKindFlow.CONFLICT_NARROW -> 1
        SlotKindFlow.LONG, SlotKindFlow.DOUBLE, SlotKindFlow.CONFLICT_WIDE -> 2
        SlotKindFlow.OBJECT -> 4
        SlotKindFlow.CONFLICT -> 7
        else -> 0
    }
}

private fun merge(
    first: Byte,
    second: Byte,
): Byte {

    if (first == second || second == SlotKindFlow.UNDEFINED) {
        return first
    }
    if (first == SlotKindFlow.UNDEFINED) {
        return second
    }

    if (first < SlotKindFlow.CONFLICT_NARROW && second < SlotKindFlow.CONFLICT_NARROW) {
        val firstAny = first >= SlotKindFlow.ANY_NARROW
        val secondAny = second >= SlotKindFlow.ANY_NARROW
        if (firstAny && secondAny) {
            return maxOf(first, second)
        }
        if (firstAny) {
            return second
        }
        if (secondAny) {
            return first
        }
    }

    return when (width(first) or width(second)) {
        1 -> SlotKindFlow.CONFLICT_NARROW
        2 -> SlotKindFlow.CONFLICT_WIDE
        else -> SlotKindFlow.CONFLICT
    }
}

private fun Instruction.alwaysJumps(): Boolean? {
    return when (this) {
        is AdminInstruction.JumpIfI -> operand != 0L
        is AdminInstruction.JumpIfZeroI -> operand == 0L
        is AdminInstruction.JumpIfCopyI -> operand != 0L
        else -> null
    }
}

private class BlockExits(
    blocks: BasicBlocks,
    instructions: Array<Instruction>,
    modes: ByteArray,
    jumpTable: JumpTable,
) {
    private val exits = ByteArray(blocks.leaders.size)

    init {
        for (block in exits.indices) {

            val last = blocks.end(block) - 1
            val taken = instructions[last].alwaysJumps()
            val copies = modes[last] == SlotWriteTable.CONDITIONAL

            var exit = 0
            if (taken != false) {
                exit = exit or JUMPS
            }
            if (taken != true && (copies || jumpTable.fallsThrough[last])) {
                exit = exit or FALLS_THROUGH
            }
            if (copies) {
                exit = exit or COPIES_ON_JUMP
            }

            exits[block] = exit.toByte()
        }
    }

    fun jumps(block: Int): Boolean {
        return exits[block].toInt() and JUMPS != 0
    }

    fun fallsThrough(block: Int): Boolean {
        return exits[block].toInt() and FALLS_THROUGH != 0
    }

    fun copiesOnJump(block: Int): Boolean {
        return exits[block].toInt() and COPIES_ON_JUMP != 0
    }

    private companion object {
        const val JUMPS = 1
        const val FALLS_THROUGH = 2
        const val COPIES_ON_JUMP = 4
    }
}

private fun retypeRestarts(
    table: InstructionTable,
    size: Int,
    parameters: List<ValueType>,
    kinds: ByteArray,
    sources: IntArray,
) {

    val writes = table.writes

    for (position in 0 until size) {
        if (!table.restartsFunction(position)) {
            continue
        }
        for (index in writes.start[position] until writes.end(position)) {
            kinds[index] = SlotKindFlow.kindOf(parameters[writes.slots[index]])
            sources[index] = SlotWriteTable.NOT_A_COPY
        }
    }
}

private fun entryKinds(
    parameters: List<ValueType>,
    frameSlots: Int,
    initialValues: LongArray,
    initialised: BooleanArray,
    localTypes: Array<ValueType?>,
): ByteArray {

    val entry = ByteArray(frameSlots)
    parameters.forEachIndexed { index, type -> entry[index] = SlotKindFlow.kindOf(type) }
    for (slot in parameters.size until frameSlots) {
        if (!initialised[slot]) {
            continue
        }
        entry[slot] = if (localTypes[slot] is ValueType.Reference) {
            SlotKindFlow.OBJECT
        } else {
            WriteKinds.constantKind(initialValues[slot])
        }
    }

    return entry
}

private fun fixedKinds(
    table: InstructionTable,
    parameters: List<ValueType>,
    localTypes: Array<ValueType?>,
    entry: ByteArray,
    kinds: ByteArray,
    sources: IntArray,
    hasCopies: Boolean,
    edges: EdgeTransfers,
): ByteArray {

    val frameSlots = entry.size
    val slots = table.writes.slots
    val writeCount = table.writes.count
    val fixed = ByteArray(frameSlots)
    val immediates = ByteArray(frameSlots)
    val written = BooleanArray(frameSlots)

    for (slot in 0 until frameSlots) see(fixed, immediates, slot, entry[slot])
    for (index in 0 until writeCount) {
        written[slots[index]] = true
        if (sources[index] == SlotWriteTable.NOT_A_COPY) {
            see(fixed, immediates, slots[index], kinds[index])
        }
    }
    for (edge in edges.handlers) {
        edge.payloadSlots.forEachIndexed { field, slot ->
            written[slot] = true
            see(fixed, immediates, slot, edge.payloadKinds[field])
        }
        if (edge.carriesException) {
            written[edge.referenceSlot] = true
            see(fixed, immediates, edge.referenceSlot, SlotKindFlow.OBJECT)
        }
    }

    val spread = if (hasCopies) CopyKindPropagation(slots, sources, writeCount, fixed) else null
    if (spread != null) {
        for (slot in 0 until frameSlots) {
            if (fixed[slot] != SlotKindFlow.UNDEFINED) {
                spread.push(slot)
            }
        }
        spread.drain()
    }

    for (slot in 0 until frameSlots) {
        val kind = fixed[slot]
        val mixed = when {
            kind == SlotKindFlow.CONFLICT -> false
            kind == SlotKindFlow.OBJECT -> immediates[slot] != SlotKindFlow.UNDEFINED
            kind == SlotKindFlow.UNDEFINED ->
                immediates[slot] != SlotKindFlow.UNDEFINED && (written[slot] || slot < parameters.size || localTypes[slot] != null)
            else -> immediates[slot] == SlotKindFlow.ANY_WIDE && !SlotKindFlow.wide(kind)
        }
        if (mixed) {
            fixed[slot] = SlotKindFlow.CONFLICT
            spread?.push(slot)
        }
    }

    spread?.drain()

    return fixed
}

private fun hasCopy(
    sources: IntArray,
    writeCount: Int,
): Boolean {

    for (index in 0 until writeCount) {
        if (sources[index] != SlotWriteTable.NOT_A_COPY) {
            return true
        }
    }

    return false
}

private fun see(
    fixed: ByteArray,
    immediates: ByteArray,
    slot: Int,
    kind: Byte,
) {
    when {
        SlotKindFlow.definite(kind) ->
            fixed[slot] = if (fixed[slot] == SlotKindFlow.UNDEFINED || fixed[slot] == kind) kind else SlotKindFlow.CONFLICT
        kind == SlotKindFlow.ANY_NARROW || kind == SlotKindFlow.ANY_WIDE -> immediates[slot] = maxOf(immediates[slot], kind)
    }
}

private class CopyKindPropagation(
    slots: IntArray,
    sources: IntArray,
    writeCount: Int,
    private val fixed: ByteArray,
) {
    private val start = IntArray(fixed.size + 1)
    private val destinations: IntArray
    private val pending = IntArray(fixed.size)
    private val queued = BooleanArray(fixed.size)
    private var top = 0

    init {

        for (index in 0 until writeCount) {
            if (sources[index] != SlotWriteTable.NOT_A_COPY) {
                start[sources[index] + 1]++
            }
        }
        for (slot in fixed.indices) start[slot + 1] += start[slot]

        destinations = IntArray(start[fixed.size])
        val next = start.copyOf(fixed.size)
        for (index in 0 until writeCount) {
            val source = sources[index]
            if (source != SlotWriteTable.NOT_A_COPY) {
                destinations[next[source]++] = slots[index]
            }
        }
    }

    fun push(slot: Int) {

        if (queued[slot]) {
            return
        }

        queued[slot] = true
        pending[top++] = slot
    }

    fun drain() {
        while (top > 0) {

            val source = pending[--top]
            queued[source] = false
            val kind = fixed[source]

            for (edge in start[source] until start[source + 1]) {
                val slot = destinations[edge]
                val current = fixed[slot]
                if (current == SlotKindFlow.CONFLICT) {
                    continue
                }
                val next = if (current == SlotKindFlow.UNDEFINED || current == kind) kind else SlotKindFlow.CONFLICT
                if (next != current) {
                    fixed[slot] = next
                    push(slot)
                }
            }
        }
    }
}

private class SlotKindDataflow(
    private val table: InstructionTable,
    function: CirFunction,
    private val blocks: BasicBlocks,
    private val dense: IntArray,
    private val count: Int,
    private val kinds: ByteArray,
    private val sources: IntArray,
    private val initial: ByteArray,
    private val edges: EdgeTransfers,
) {
    private val instructions = function.instructions
    private val size = instructions.size
    private val regions = function.exceptions?.regions.orEmpty()
    private val writes = table.writes
    private val slots = table.writes.slots
    private val modes = table.writes.modes
    private val jumps = table.jumps
    private val leaders = blocks.leaders
    private val blockAt = blocks.blockAt

    val states = arrayOfNulls<ByteArray>(leaders.size)
    private val worklist = BlockWorklist(leaders.size)
    private val hasRegions = regions.isNotEmpty()
    private val handlerEntryScratch = if (hasRegions && count > 0) ByteArray(count) else NO_HANDLER_SCRATCH
    private val catchTransfers = if (hasRegions && count > 0) CatchTransfers() else null
    private val caught = if (hasRegions) arrayOfNulls<ByteArray>(regions.size) else EMPTY_CAUGHT

    fun solve(
        entry: ByteArray,
        tracked: IntArray,
        hasCopy: Boolean,
        hasSelect: Boolean,
    ) {
        if (count == 0) {
            solveFixed(hasCopy, hasSelect)
            return
        }

        val state = ByteArray(count)
        val exits = BlockExits(blocks, instructions, modes, jumps)
        if (leaders.isNotEmpty()) {
            states[0] = ByteArray(count) { index -> entry[tracked[index]] }
            worklist.add(0)
        }

        var current = worklist.next()
        while (current >= 0) {

            val start = leaders[current]
            val last = blocks.end(current) - 1
            checkNotNull(states[current]).copyInto(state)

            if (hasRegions) {
                for (position in start until last) {
                    raiseAt(position, state)
                    transfer(position, state)
                }
                raiseAt(last, state)
            } else {
                for (position in start until last) {
                    transfer(position, state)
                }
            }

            if (exits.copiesOnJump(current)) {

                val index = writes.start[last]
                val slot = dense[slots[index]]
                kinds[index] = resolve(index, state)

                if (exits.jumps(current)) {
                    val previous = if (slot >= 0) state[slot] else SlotKindFlow.UNDEFINED
                    assign(index, state)
                    for (edge in jumps.start[last] until jumps.end(last)) flowInto(jumps.targets[edge], state)
                    if (slot >= 0) {
                        state[slot] = previous
                    }
                }
                if (exits.fallsThrough(current)) {
                    flowInto(last + 1, state)
                }
            } else {

                transfer(last, state)

                if (exits.jumps(current)) {
                    for (edge in jumps.start[last] until jumps.end(last)) flowInto(jumps.targets[edge], state)
                }
                if (exits.fallsThrough(current)) {
                    flowInto(last + 1, state)
                }
            }

            current = worklist.next()
        }
    }

    private fun solveFixed(
        hasCopy: Boolean,
        hasSelect: Boolean,
    ) {
        if (leaders.isNotEmpty()) {
            states[0] = REACHED
            worklist.add(0)
        }

        val needsTransfer = hasCopy || hasSelect
        var current = worklist.next()
        while (current >= 0) {

            val start = leaders[current]
            val last = blocks.end(current) - 1
            if (hasRegions) {
                for (position in start until last) {
                    raiseFixedAt(position)
                    if (needsTransfer) {
                        transferFixed(position)
                    }
                }
                raiseFixedAt(last)
            } else if (hasSelect) {
                for (position in start until last) {
                    transferFixed(position)
                }
            } else if (hasCopy) {
                copyInitialKinds(writes.start[start], writes.start[last])
            }

            val instruction = instructions[last]
            val taken = instruction.alwaysJumps()
            if (modes[last] == SlotWriteTable.CONDITIONAL) {
                if (hasCopy) {
                    copyInitialKinds(writes.start[last], writes.start[last] + 1)
                }
                if (taken != false) {
                    for (edge in jumps.start[last] until jumps.end(last)) flowIntoFixed(jumps.targets[edge])
                }
                if (taken != true) {
                    flowIntoFixed(last + 1)
                }
            } else {
                if (needsTransfer) {
                    transferFixed(last)
                }
                if (taken != false) {
                    for (edge in jumps.start[last] until jumps.end(last)) flowIntoFixed(jumps.targets[edge])
                }
                if (taken != true && jumps.fallsThrough[last]) {
                    flowIntoFixed(last + 1)
                }
            }

            current = worklist.next()
        }
    }

    private fun flowIntoFixed(target: Int) {

        if (target >= size) {
            return
        }

        val destination = blockAt[target]
        if (states[destination] == null) {
            states[destination] = REACHED
            worklist.add(destination)
        }
    }

    private fun raiseFixedAt(position: Int) {

        if (!edges.raises(position)) {
            return
        }

        var current = table.innermostRegion(position)
        while (current >= 0) {
            if (caught[current] == null) {
                caught[current] = REACHED
                edges.forEachRegionHandler(current) { edge -> flowIntoFixed(edge.target) }
            }
            current = edges.parent(current)
        }
    }

    private fun transferFixed(position: Int) {

        val from = writes.start[position]
        val to = writes.end(position)
        if (from == to) {
            return
        }

        if (modes[position] == SlotWriteTable.SELECT) {
            val firstSource = sources[from]
            val secondSource = sources[from + 1]
            val first = if (firstSource == SlotWriteTable.NOT_A_COPY) kinds[from] else initial[firstSource]
            val second = if (secondSource == SlotWriteTable.NOT_A_COPY) kinds[from + 1] else initial[secondSource]
            val kind = if (SlotKindFlow.definite(first) && SlotKindFlow.definite(second)) first else merge(first, second)
            kinds[from] = kind
            kinds[from + 1] = kind
            return
        }

        copyInitialKinds(from, to)
    }

    private fun copyInitialKinds(
        from: Int,
        to: Int,
    ) {
        for (index in from until to) {
            val source = sources[index]
            if (source != SlotWriteTable.NOT_A_COPY) {
                kinds[index] = initial[source]
            }
        }
    }

    private fun flowInto(
        target: Int,
        incoming: ByteArray,
    ) {

        if (target >= size) {
            return
        }

        val destination = blockAt[target]
        val existing = states[destination]
        if (existing == null) {
            states[destination] = incoming.copyOf()
            worklist.add(destination)
            return
        }

        if (mergeInto(existing, incoming)) {
            worklist.add(destination)
        }
    }

    private fun handlers(
        region: Int,
        state: ByteArray,
    ) {
        val transfers = checkNotNull(catchTransfers)
        edges.forEachRegionHandler(region) { edge ->
            transfers.apply(edge, state, handlerEntryScratch, dense)
            flowInto(edge.target, handlerEntryScratch)
        }
    }

    private fun raiseAt(
        position: Int,
        state: ByteArray,
    ) {

        if (!edges.raises(position)) {
            return
        }

        var current = table.innermostRegion(position)
        while (current >= 0) {

            val existing = caught[current]
            if (existing == null) {
                val created = state.copyOf()
                caught[current] = created
                handlers(current, created)
            } else if (mergeInto(existing, state)) {
                handlers(current, existing)
            }

            current = edges.parent(current)
        }
    }

    private fun mergeInto(
        existing: ByteArray,
        state: ByteArray,
    ): Boolean {

        var changed = false
        for (index in 0 until count) {
            if (mergeAt(existing, index, state[index])) {
                changed = true
            }
        }

        return changed
    }

    private fun resolve(
        index: Int,
        state: ByteArray,
    ): Byte {

        val source = sources[index]
        if (source == SlotWriteTable.NOT_A_COPY) {
            return kinds[index]
        }

        return if (dense[source] >= 0) state[dense[source]] else initial[source]
    }

    private fun assign(
        index: Int,
        state: ByteArray,
    ) {
        val slot = dense[slots[index]]
        if (slot >= 0) {
            state[slot] = kinds[index]
        }
    }

    private fun transfer(
        position: Int,
        state: ByteArray,
    ) {

        val from = writes.start[position]
        val to = writes.end(position)
        if (from == to) {
            return
        }

        if (to - from == 1 || modes[position] == SlotWriteTable.SEQUENTIAL) {
            for (index in from until to) {
                kinds[index] = resolve(index, state)
                assign(index, state)
            }
            return
        }

        if (modes[position] == SlotWriteTable.SELECT) {
            val first = resolve(from, state)
            val second = resolve(from + 1, state)
            val kind = if (SlotKindFlow.definite(first) && SlotKindFlow.definite(second)) first else merge(first, second)
            kinds[from] = kind
            kinds[from + 1] = kind
            assign(from, state)
            return
        }

        for (index in from until to) kinds[index] = resolve(index, state)
        for (index in from until to) assign(index, state)
    }

    private companion object {
        val REACHED = ByteArray(0)
        val NO_HANDLER_SCRATCH = ByteArray(0)
        val EMPTY_CAUGHT = emptyArray<ByteArray?>()
    }
}

private fun mergeAt(
    existing: ByteArray,
    index: Int,
    kind: Byte,
): Boolean {

    val merged = merge(existing[index], kind)
    if (merged == existing[index]) {
        return false
    }

    existing[index] = merged

    return true
}

private const val HOME_MASK = 0x1F
private const val ANY_NARROW_BIT = 1 shl 5
private const val ANY_WIDE_BIT = 1 shl 6

private fun homeKinds(
    table: InstructionTable,
    blocks: BasicBlocks,
    states: Array<ByteArray?>,
    parameters: List<ValueType>,
    localTypes: Array<ValueType?>,
    entry: ByteArray,
    kinds: ByteArray,
    edges: EdgeTransfers,
): ByteArray {

    val frameSlots = entry.size
    val leaders = blocks.leaders
    val writes = table.writes
    val slots = writes.slots
    val homes = ByteArray(frameSlots)
    var hasUndecidedKind = false

    for (slot in 0 until frameSlots) {
        if (slot < parameters.size || localTypes[slot] != null) {
            hasUndecidedKind = noteHomeKind(homes, slot, entry[slot]) || hasUndecidedKind
        }
    }
    for (current in leaders.indices) {
        if (states[current] == null) {
            continue
        }
        for (index in writes.start[leaders[current]] until writes.start[blocks.end(current)]) {
            hasUndecidedKind = noteHomeKind(homes, slots[index], kinds[index]) || hasUndecidedKind
        }
    }
    for (edge in edges.handlers) {
        edge.payloadSlots.forEachIndexed { field, slot ->
            hasUndecidedKind = noteHomeKind(homes, slot, edge.payloadKinds[field]) || hasUndecidedKind
        }
        if (edge.carriesException) {
            noteHomeKind(homes, edge.referenceSlot, SlotKindFlow.OBJECT)
        }
    }

    if (!hasUndecidedKind) {
        return homes
    }

    val wideHomes = SlotKindFlow.homeBit(SlotKindFlow.LONG) or SlotKindFlow.homeBit(SlotKindFlow.DOUBLE)
    val objectHome = SlotKindFlow.homeBit(SlotKindFlow.OBJECT)
    for (slot in 0 until frameSlots) {

        val homeBits = homes[slot].toInt()
        val anyNarrow = (homeBits and ANY_NARROW_BIT) != 0
        val anyWide = (homeBits and ANY_WIDE_BIT) != 0
        if (!anyNarrow && !anyWide) {
            continue
        }

        var mask = homeBits and HOME_MASK
        if (mask == 0) {
            val declared = localTypes[slot]?.let { type -> SlotKindFlow.kindOf(type) }
            mask = SlotKindFlow.homeBit(declared ?: if (anyWide) SlotKindFlow.LONG else SlotKindFlow.INT)
        }
        if (anyNarrow && mask == objectHome && localTypes[slot] !is ValueType.Reference) {
            mask = mask or SlotKindFlow.homeBit(SlotKindFlow.INT)
        }
        if (anyWide && mask and wideHomes == 0 && !(mask == objectHome && localTypes[slot] is ValueType.Reference)) {
            mask = mask or SlotKindFlow.homeBit(SlotKindFlow.LONG)
        }

        homes[slot] = mask.toByte()
    }

    return homes
}

private fun noteHomeKind(
    homes: ByteArray,
    slot: Int,
    kind: Byte,
): Boolean {
    return when {
        SlotKindFlow.definite(kind) -> {
            homes[slot] = (homes[slot].toInt() or SlotKindFlow.homeBit(kind)).toByte()
            false
        }
        kind == SlotKindFlow.ANY_NARROW -> {
            homes[slot] = (homes[slot].toInt() or ANY_NARROW_BIT).toByte()
            true
        }
        kind == SlotKindFlow.ANY_WIDE -> {
            homes[slot] = (homes[slot].toInt() or ANY_WIDE_BIT).toByte()
            true
        }
        else -> false
    }
}
