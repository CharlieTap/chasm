package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.compiler.backend.function.SlotKindFlow

internal class SlotKindConflict(
    val slot: Int,
    val kind: Byte,
    val position: Int,
) : LoweringRejection("slot $slot is read with conflicting kinds")

internal open class HomeMismatch(
    message: String,
) : LoweringRejection(message) {
    constructor(
        slot: Int,
        position: Int,
    ) : this("unexpected write of slot $slot at $position")
}

internal class SlotKindCursor(
    private val homes: RegisterHomes?,
    frameSlots: Int,
) {
    private val flow = homes?.flow
    private val state = flow?.workingKinds(frameSlots) ?: EMPTY_STATE

    private var tracked = Int.MIN_VALUE
    private var blockStart = Int.MIN_VALUE
    private var blockEnd = Int.MIN_VALUE
    private var blockReached = true

    var position = PROLOGUE
        private set

    fun moveTo(position: Int): Boolean {

        this.position = position
        if (flow == null || position == PROLOGUE) {
            return true
        }

        if (position < blockStart || position >= blockEnd) {
            blockStart = position
            blockEnd = flow.blockEnd(position)
            blockReached = flow.reached(position)
            flow.before(position, state)
        } else if (tracked != position) {
            flow.before(position, state)
        }
        tracked = position

        return blockReached
    }

    fun commit() {

        if (flow == null || tracked != position) {
            return
        }

        flow.advance(position, state)
        tracked = position + 1
    }

    fun atLeader(): Boolean {
        return homes?.flow?.leader(position) == true
    }

    fun state(slot: Int): Byte {
        return if (homes == null) SlotKindFlow.LONG else state[slot]
    }

    fun commitWrite(
        slot: Int,
        kind: Byte,
    ) {
        val homes = homes ?: return
        if (homes.flow.tracks(slot)) {
            state[slot] = kind
        }
    }

    fun readKind(
        slot: Int,
        natural: Byte,
    ): Byte {
        val homes = homes ?: return SlotKindFlow.LONG
        return read(homes, slot, state[slot], natural)
    }

    private fun read(
        homes: RegisterHomes,
        slot: Int,
        kind: Byte,
        natural: Byte,
    ): Byte {

        if (kind == SlotKindFlow.OBJECT || natural == SlotKindFlow.OBJECT) {
            return objectRead(homes, slot, kind)
        }

        val pin = homes.pin(slot)
        if (pin != SlotKindFlow.UNDEFINED) {
            return pin
        }
        if (SlotKindFlow.definite(kind)) {
            return kind
        }
        if (kind >= SlotKindFlow.CONFLICT_NARROW) {
            throw SlotKindConflict(slot, kind, position)
        }

        val homeKind = anyHome(homes.mask(slot), natural)
        if (homeKind == SlotKindFlow.NONE) {
            throw HomeMismatch(slot, position)
        }
        return homeKind
    }

    private fun objectRead(
        homes: RegisterHomes,
        slot: Int,
        kind: Byte,
    ): Byte {

        if (kind != SlotKindFlow.OBJECT && SlotKindFlow.definite(kind)) {
            throw HomeMismatch(slot, position)
        }
        if (homes.mask(slot) and SlotKindFlow.homeBit(SlotKindFlow.OBJECT) == 0) {
            throw HomeMismatch(slot, position)
        }

        return SlotKindFlow.OBJECT
    }

    fun writeKind(slot: Int): Byte {

        val homes = homes ?: return SlotKindFlow.LONG
        val pin = homes.pin(slot)
        if (position == PROLOGUE) {
            val entry = homes.flow.entryKind(slot)
            return if (entry == SlotKindFlow.OBJECT || pin == SlotKindFlow.UNDEFINED) entry else pin
        }

        val kind = homes.flow.written(position, slot)
        if (kind == SlotKindFlow.NONE) {
            throw HomeMismatch(slot, position)
        }
        if (kind == SlotKindFlow.OBJECT || kind == SlotKindFlow.UNDEFINED || pin == SlotKindFlow.UNDEFINED) {
            return unpinned(slot, kind)
        }
        return pin
    }

    fun representation(
        slot: Int,
        kind: Byte,
    ): Byte {
        val homes = homes ?: return SlotKindFlow.LONG
        val pin = homes.pin(slot)
        return if (kind == SlotKindFlow.OBJECT || kind == SlotKindFlow.UNDEFINED || pin == SlotKindFlow.UNDEFINED) unpinned(slot, kind) else pin
    }

    private fun unpinned(
        slot: Int,
        kind: Byte,
    ): Byte {
        if (kind >= SlotKindFlow.CONFLICT_NARROW) {
            throw SlotKindConflict(slot, kind, position)
        }
        return kind
    }

    fun represents(
        slot: Int,
        kind: Byte,
    ): Boolean {
        val homes = homes ?: return true
        return homes.pin(slot) != SlotKindFlow.UNDEFINED || state[slot] == kind
    }

    fun homeMask(slot: Int): Int {
        val homes = homes ?: return SlotKindFlow.homeBit(SlotKindFlow.LONG)
        return homes.mask(slot)
    }

    fun pin(slot: Int): Byte {
        return homes?.pin(slot) ?: SlotKindFlow.UNDEFINED
    }

    companion object {
        const val PROLOGUE = -1
        private val EMPTY_STATE = ByteArray(0)
    }
}
