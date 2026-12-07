@file:OptIn(ExperimentalAtomicApi::class)

package io.github.charlietap.klaas

import io.github.charlietap.klaas.internal.ConstantPool
import io.github.charlietap.klaas.internal.MAX_UNSIGNED_SHORT
import io.github.charlietap.klaas.internal.code.CodeEdits
import io.github.charlietap.klaas.internal.code.FrameTable
import io.github.charlietap.klaas.internal.code.SlotMaxima
import io.github.charlietap.klaas.internal.code.localsInUse
import io.github.charlietap.klaas.internal.getU16
import io.github.charlietap.klaas.internal.grown
import io.github.charlietap.klaas.internal.putU16
import io.github.charlietap.klaas.internal.putU32
import io.github.charlietap.klaas.internal.switchPadding
import kotlin.concurrent.atomics.AtomicLong
import kotlin.concurrent.atomics.ExperimentalAtomicApi

internal const val MAX_CODE_BYTES = 65535

private val serialBlocks = AtomicLong(0L)

internal enum class MethodState {
    Closed,
    Accepting,
    Assembled,
}

public class CodeEmitter internal constructor(
    private val pool: ConstantPool,
    private val frames: FrameTable,
    private val edits: CodeEdits,
    private val maxima: SlotMaxima,
    capacity: KlaasCapacity,
) {

    internal var arena = ByteArray(capacity.codeBytes)
        private set

    internal var end = 0
        private set

    internal var methodCount = 0
        private set

    internal var sites = IntArray(1024)
        private set

    internal var siteCount = 0
        private set

    private var relocatable = false

    private var position = 0
    private var limit = 0
    private var methodStart = 0
    private var codeStart = 0
    private var codeLimit = 0
    private var state = MethodState.Closed

    private var stack = 0
    private var maxStack = 0
    private var markedPeak = 0
    private var raisedStack = 0
    private var maxLocals = 0
    private var localUses = IntArray(256)
    private var peakDepth = 0
    private var firstPeakSite = FRAME_SITE
    private var lastPeakSite = FRAME_SITE
    private var terminatorEnd = -1
    private var farSite = NONE
    private var farLabel = 0
    private var edited = false
    private var codeDeleted = false
    private var method: JvmMethod? = null
    private var kind = MethodKind.Static
    private var thisInitialized = false
    private val parameterTypes = FrameTypes()

    private var serial = 0L
    private var serialBlockEnd = 0L
    private var methodSerial = NO_SERIAL

    private var labels = IntArray(256)
    private var labelBinds = IntArray(256)
    private var labelCount = 0
    private var bindCount = 0

    private var branches = IntArray(BRANCH_RECORD * 256)
    private var branchCount = 0

    private var marks = IntArray(MARK_RECORD * 16)
    private var markCount = 0

    private var moves = IntArray(MOVE_RECORD * 4)
    private var moveCount = 0

    private var switches = IntArray(16)
    private var switchCount = 0

    private var targets = IntArray(TARGET_RECORD * 32)
    private var targetCount = 0

    private var handlers = IntArray(HANDLER_RECORD * 16)
    private var handlerCount = 0
    private var handlerEnds = IntArray(16)

    private var lines = IntArray(LINE_RECORD * 64)
    private var lineCount = 0
    private var sealedLines = 0

    private var patchSites = IntArray(16)
    private var patchCount = 0

    private var methodSites = 0
    private val poolMark = IntArray(ConstantPool.MARK_SIZE)

    internal val isOpen: Boolean
        get() {
            return state != MethodState.Closed
        }

    private var assembledCodeBytes = 0

    public val codeBytes: Int
        get() {
            if (state === MethodState.Accepting) {
                return position - codeStart
            }
            return settledCodeBytes()
        }

    private fun settledCodeBytes(): Int {
        check(state == MethodState.Assembled) { "No method is open" }
        return assembledCodeBytes
    }

    public val fallsThrough: Boolean
        get() {
            return terminatorEnd != position
        }

    internal fun clear(relocatable: Boolean) {
        this.relocatable = relocatable
        end = 0
        position = 0
        limit = 0
        methodCount = 0
        siteCount = 0
        state = MethodState.Closed
        methodSerial = NO_SERIAL
    }

    internal fun begin(
        access: Int,
        method: JvmMethod,
        kind: MethodKind,
        maxCodeBytes: Int,
    ) {

        this.method = method
        this.kind = kind
        thisInitialized = false

        pool.save(poolMark)
        methodSites = siteCount
        methodStart = end
        codeStart = methodStart + HEADER
        if (codeStart > arena.size) {
            arena = arena.grown(codeStart)
        }

        try {
            putU16(arena, methodStart, access)
            index(methodStart + 2, pool.utf8(method.name))
            index(methodStart + 4, pool.utf8(method.descriptor))
            putU16(arena, methodStart + 6, 1)
            index(methodStart + 8, pool.utf8(CODE))
        } catch (failure: KlaasException) {
            pool.restore(poolMark)
            siteCount = methodSites
            throw failure
        }

        position = codeStart
        codeLimit = minOf(codeStart.toLong() + maxCodeBytes, Int.MAX_VALUE.toLong()).toInt()
        limit = minOf(arena.size, codeLimit)
        stack = 0
        maxStack = 0
        markedPeak = 0
        raisedStack = 0
        localUses.fill(0, 0, maxLocals)
        maxLocals = if (kind == MethodKind.Static) method.argumentSlots else method.argumentSlots + 1
        if (maxLocals > localUses.size) {
            localUses = localUses.grown(maxLocals)
        }
        peakDepth = 0
        firstPeakSite = FRAME_SITE
        lastPeakSite = FRAME_SITE
        terminatorEnd = -1
        farSite = NONE
        codeDeleted = false
        labelCount = 0
        bindCount = 0
        branchCount = 0
        markCount = 0
        moveCount = 0
        switchCount = 0
        targetCount = 0
        handlerCount = 0
        lineCount = 0
        sealedLines = 0
        patchCount = 0
        frames.reset()
        if (kind == MethodKind.Constructor) {
            frames.startWithUninitializedThis()
        }
        edits.reset()
        methodSerial = nextSerial()
        state = MethodState.Accepting
    }

    internal fun declare(
        access: Int,
        method: JvmMethod,
    ) {

        if (end + 8 > arena.size) {
            arena = arena.grown(end + 8)
        }

        val name = pool.utf8(method.name)
        val descriptor = pool.utf8(method.descriptor)
        putU16(arena, end, access)
        index(end + 2, name)
        index(end + 4, descriptor)
        putU16(arena, end + 6, 0)
        end += 8
        position = end
        methodCount++
    }

    public fun label(): Label {
        if (labelCount > HANDLE_INDEX_MASK) {
            throw tooManyHandles("labels")
        }
        if (labelCount == labels.size) {
            labels = labels.grown(labelCount + 1)
            labelBinds = labelBinds.grown(labelCount + 1)
        }
        labels[labelCount] = UNUSED
        return Label(handleOf(labelCount++))
    }

    public fun bind(label: Label) {

        val id = indexOf(label.handle, "label")
        val labelState = labels[id]
        check(labelState < 0) { "Label is already bound" }
        val here = position - codeStart
        labels[id] = here
        labelBinds[id] = bindCount++

        var site = if (labelState == UNUSED || labelState == TARGETED) -1 else -labelState - 2
        while (site >= 0) {
            val at = codeStart + site
            val link = getU16(arena, at + 1)
            val distance = here - site
            if (distance > Short.MAX_VALUE) {
                recordFarBranch(site, id)
            }
            putU16(arena, at + 1, distance)
            site = if (link == 0) -1 else site - link
        }
    }

    public fun boundLabel(): Label {
        val label = label()
        bind(label)
        return label
    }

    public fun instruction(instruction: Instruction) {
        val bits = instruction.bits
        emit1(bits, ((bits ushr 8) and 0xF) - 8)
    }

    public fun load(
        kind: LocalKind,
        local: Int,
    ) {
        val bits = kind.bits
        val slots = bits ushr 4
        if (local >= 0 && local <= 3) {
            emit1(0x1A + (bits and 0xF) * 4 + local, slots)
        } else if (local >= 0 && local <= 255) {
            emit2(0x15 + (bits and 0xF), local, slots)
        } else {
            wideVariable(0x15 + (bits and 0xF), local, slots, slots)
        }
        useLocal(local + slots - 1)
    }

    public fun store(
        kind: LocalKind,
        local: Int,
    ) {
        val bits = kind.bits
        val slots = bits ushr 4
        if (local >= 0 && local <= 3) {
            emit1(0x3B + (bits and 0xF) * 4 + local, -slots)
        } else if (local >= 0 && local <= 255) {
            emit2(0x36 + (bits and 0xF), local, -slots)
        } else {
            wideVariable(0x36 + (bits and 0xF), local, slots, -slots)
        }
        useLocal(local + slots - 1)
    }

    public fun increment(
        local: Int,
        amount: Int,
    ) {
        if (local >= 0 && local <= 255 && amount >= Byte.MIN_VALUE && amount <= Byte.MAX_VALUE) {
            val at = reserve(3)
            val arena = arena
            arena[at] = 0x84.toByte()
            arena[at + 1] = local.toByte()
            arena[at + 2] = amount.toByte()
        } else {
            wideIncrement(local, amount)
        }
        useLocal(local)
    }

    private fun wideIncrement(
        local: Int,
        amount: Int,
    ) {
        require(local in 0 until MAX_UNSIGNED_SHORT && amount in Short.MIN_VALUE..Short.MAX_VALUE) { "Increment of local $local by $amount cannot be encoded" }
        val at = reserve(6)
        arena[at] = 0xC4.toByte()
        arena[at + 1] = 0x84.toByte()
        putU16(arena, at + 2, local)
        putU16(arena, at + 4, amount)
    }

    public fun const(value: Int) {
        if (value >= -1 && value <= 5) {
            emit1(0x03 + value, 1)
        } else if (value >= Byte.MIN_VALUE && value <= Byte.MAX_VALUE) {
            emit2(0x10, value, 1)
        } else if (value >= Short.MIN_VALUE && value <= Short.MAX_VALUE) {
            emit3(0x11, value, 1)
        } else {
            pooledInt(value)
        }
    }

    private fun pooledInt(value: Int) {
        emitMember(0x13, interned { pool.int(value) }, 1)
    }

    public fun const(value: Long) {
        if (value == 0L || value == 1L) {
            emit1(0x09 + value.toInt(), 2)
        } else {
            pooledLong(value)
        }
    }

    private fun pooledLong(value: Long) {
        emitMember(0x14, interned { pool.long(value) }, 2)
    }

    public fun const(value: Float) {
        constFloatBits(value.toRawBits())
    }

    public fun constFloatBits(bits: Int) {
        when (bits) {
            0 -> {
                emit1(0x0B, 1)
            }
            ONE_FLOAT -> {
                emit1(0x0C, 1)
            }
            TWO_FLOAT -> {
                emit1(0x0D, 1)
            }
            else -> {
                pooledFloat(bits)
            }
        }
    }

    private fun pooledFloat(bits: Int) {
        emitMember(0x13, interned { pool.float(bits) }, 1)
    }

    public fun const(value: Double) {
        constDoubleBits(value.toRawBits())
    }

    public fun constDoubleBits(bits: Long) {
        when (bits) {
            0L -> {
                emit1(0x0E, 2)
            }
            ONE_DOUBLE -> {
                emit1(0x0F, 2)
            }
            else -> {
                pooledDouble(bits)
            }
        }
    }

    private fun pooledDouble(bits: Long) {
        emitMember(0x14, interned { pool.double(bits) }, 2)
    }

    public fun const(value: String) {
        emitMember(0x13, stringIndex(value), 1)
    }

    public fun const(type: ReferenceType) {
        emitMember(0x13, classIndex(type), 1)
    }

    public fun patchableInt(): IntPatch {

        check(patchCount <= HANDLE_INDEX_MASK) { "More than ${HANDLE_INDEX_MASK + 1} patchable ints in one method" }
        emit3(0x11, 0, 1)
        val at = position - 3
        if (relocatable) {
            recordSite((at + 1) or PATCHABLE)
        }

        if (patchCount == patchSites.size) {
            patchSites = patchSites.grown(patchCount + 1)
        }
        patchSites[patchCount] = at - codeStart

        return IntPatch(handleOf(patchCount++))
    }

    public fun patch(
        patch: IntPatch,
        value: Int,
    ) {

        check(state == MethodState.Accepting) { "Constants are patched before the method is assembled" }
        val index = indexOf(patch.handle, "patch")
        require(index < patchCount) { "The patch belongs to another method" }
        val at = codeStart + patchSites[index]

        if (value in Short.MIN_VALUE..Short.MAX_VALUE) {
            arena[at] = 0x11
            putU16(arena, at + 1, value)
        } else {
            val constant = interned { pool.int(value) }
            arena[at] = 0x13
            putU16(arena, at + 1, constant)
        }
    }

    public fun getStatic(field: JvmField) {
        emitMember(0xB2, fieldIndex(field), field.type.slots)
    }

    public fun putStatic(field: JvmField) {
        emitMember(0xB3, fieldIndex(field), -field.type.slots)
    }

    public fun getField(field: JvmField) {
        emitMember(0xB4, fieldIndex(field), field.type.slots - 1)
    }

    public fun putField(field: JvmField) {
        emitMember(0xB5, fieldIndex(field), -field.type.slots - 1)
    }

    public fun invokeVirtual(method: JvmMethod) {
        if (method.ownerKind != MethodOwner.Class) {
            throw notOwnedByAClass(method)
        }
        emitMember(0xB6, methodIndex(method), method.returnSlots - method.argumentSlots - 1)
    }

    private fun notOwnedByAClass(method: JvmMethod): IllegalArgumentException {
        return IllegalArgumentException("invokeVirtual needs a method owned by a class: $method")
    }

    public fun invokeSpecial(method: JvmMethod) {
        emitMember(0xB7, methodIndex(method), method.returnSlots - method.argumentSlots - 1)
    }

    public fun initializeThis(constructor: JvmMethod) {
        check(kind == MethodKind.Constructor) { "initializeThis is only legal in a constructor" }
        check(!thisInitialized) { "this is already initialised" }
        check(bindCount == 0 && branchCount == 0 && switchCount == 0) {
            "initializeThis must be in straight line code from the method start: no label may be bound and no branch taken before it"
        }
        require(constructor.isConstructor) { "initializeThis needs a constructor: $constructor" }
        invokeSpecial(constructor)
        thisInitialized = true
    }

    public fun invokeStatic(method: JvmMethod) {
        emitMember(0xB8, methodIndex(method), method.returnSlots - method.argumentSlots)
    }

    public fun invokeInterface(method: JvmMethod) {
        require(method.ownerKind == MethodOwner.Interface) { "invokeInterface needs a method owned by an interface: $method" }
        require(method.argumentSlots < MAX_INVOKE_INTERFACE_COUNT) { "invokeInterface takes at most ${MAX_INVOKE_INTERFACE_COUNT - 1} argument slots: $method" }
        val index = methodIndex(method)
        val at = reserve(5)
        arena[at] = 0xB9.toByte()
        index(at + 1, index)
        arena[at + 3] = (method.argumentSlots + 1).toByte()
        arena[at + 4] = 0
        changeStack(method.returnSlots - method.argumentSlots - 1)
    }

    public fun new(type: ClassType) {
        emitMember(0xBB, classIndex(type), 1)
    }

    public fun newArray(element: ReferenceType) {
        emitMember(0xBD, classIndex(element), 0)
    }

    public fun newArray(element: PrimitiveType) {
        emit2(0xBC, element.arrayCode, 0)
    }

    public fun checkCast(type: ReferenceType) {
        emitMember(0xC0, classIndex(type), 0)
    }

    public fun instanceOf(type: ReferenceType) {
        emitMember(0xC1, classIndex(type), 0)
    }

    public fun goto(label: Label) {
        branchTo(0xA7, label)
        stack = 0
        terminatorEnd = position
    }

    public fun branch(
        condition: Condition,
        label: Label,
    ) {
        val bits = condition.bits
        branchTo(bits and 0xFF, label)
        changeStack(-(bits ushr 8))
    }

    public fun tableSwitch(
        low: Int,
        default: Label,
        targets: LabelTable,
    ) {

        val count = targets.size
        require(count > 0) { "A table switch needs at least one target" }
        require(low.toLong() + count - 1 <= Int.MAX_VALUE) { "A table switch from $low with $count targets passes the largest int key" }
        indexOf(default.handle, "label")
        for (index in 0 until count) {
            indexOf(targets[index].handle, "label")
        }

        changeStack(-1)
        val site = position - codeStart
        val padding = switchPadding(site)
        val at = reserve(1 + padding + 12 + count * 4)
        arena[at] = 0xAA.toByte()
        arena.fill(0, at + 1, at + 1 + padding)

        var slot = at + 1 + padding
        target(slot, site, default)
        putU32(arena, slot + 4, low)
        putU32(arena, slot + 8, low + count - 1)
        slot += 12
        for (index in 0 until count) {
            target(slot, site, targets[index])
            slot += 4
        }

        recordSwitch(site)
    }

    public fun lookupSwitch(
        default: Label,
        keys: IntArray,
        targets: LabelTable,
    ) {

        val count = targets.size
        require(keys.size >= count) { "A lookup switch needs a key for each target" }
        indexOf(default.handle, "label")
        for (index in 0 until count) {
            require(index == 0 || keys[index] > keys[index - 1]) { "Lookup switch keys must ascend" }
            indexOf(targets[index].handle, "label")
        }

        changeStack(-1)
        val site = position - codeStart
        val padding = switchPadding(site)
        val at = reserve(1 + padding + 8 + count * 8)
        arena[at] = 0xAB.toByte()
        arena.fill(0, at + 1, at + 1 + padding)

        var slot = at + 1 + padding
        target(slot, site, default)
        putU32(arena, slot + 4, count)
        slot += 8
        for (index in 0 until count) {
            putU32(arena, slot, keys[index])
            target(slot + 4, site, targets[index])
            slot += 8
        }

        recordSwitch(site)
    }

    public fun returnVoid() {
        opcode(0xB1)
        stack = 0
        terminatorEnd = position
    }

    public fun returnValue(kind: LocalKind) {
        val bits = kind.bits
        opcode(0xAC + (bits and 0xF))
        stack = 0
        terminatorEnd = position
    }

    public fun throwValue() {
        opcode(0xBF)
        stack = 0
        terminatorEnd = position
    }

    public fun frameType(type: ReferenceType): FrameType {
        return FrameType(FrameTable.OBJECT or (interned { pool.classRef(type) } shl 8))
    }

    public fun uninitialized(allocation: Label): FrameType {
        return FrameType(FrameTable.UNINITIALIZED or (indexOf(allocation.handle, "label") shl 8))
    }

    public val parameters: Locals
        get() {
            return Locals(handleOf(FrameTable.PARAMETERS))
        }

    public fun locals(): Locals {
        if (frames.layoutCount > HANDLE_INDEX_MASK) {
            throw tooManyHandles("locals")
        }
        return Locals(handleOf(frames.declare()))
    }

    private fun tooManyHandles(kind: String): KlaasMethodTooLargeException {
        abort()
        return KlaasMethodTooLargeException("A method holds at most ${withThousandsSeparators(HANDLE_INDEX_MASK + 1)} $kind", null)
    }

    public fun locals(types: FrameTypes): Locals {
        val locals = locals()
        define(locals, types)
        return locals
    }

    public fun define(
        locals: Locals,
        types: FrameTypes,
    ) {
        check(state == MethodState.Accepting) { "Locals are defined before the method is assembled" }
        frames.define(indexOf(locals.handle, "locals"), types.types, types.size)
    }

    public fun frame(locals: Locals) {
        check(thisInitialized || kind != MethodKind.Constructor) { "A constructor's frames come after initializeThis" }
        frames.add(position - codeStart, indexOf(locals.handle, "locals"), 0, 0)
        stack = 0
    }

    public fun frame(
        locals: Locals,
        stack: FrameType,
    ) {
        check(thisInitialized || kind != MethodKind.Constructor) { "A constructor's frames come after initializeThis" }
        frames.add(position - codeStart, indexOf(locals.handle, "locals"), 1, stack.bits)
        setStackDepth(FrameTable.slotsOf(stack.bits))
    }

    public fun frame(
        locals: Locals,
        stack: FrameTypes,
    ) {
        if (stack.size == 0) {
            return frame(locals)
        }
        if (stack.size == 1) {
            return frame(locals, FrameType(stack.types[0]))
        }
        check(thisInitialized || kind != MethodKind.Constructor) { "A constructor's frames come after initializeThis" }
        val layout = indexOf(locals.handle, "locals")
        val start = frames.store(stack.types, stack.size)
        frames.add(position - codeStart, layout, stack.size, start)
        setStackDepth(frames.slots(start, stack.size))
    }

    public fun tryCatch(
        start: Label,
        end: Label,
        handler: Label,
        type: ClassType?,
    ) {
        val at = handlerCount * HANDLER_RECORD
        if (at + HANDLER_RECORD > handlers.size) {
            handlers = handlers.grown(at + HANDLER_RECORD)
        }
        handlers[at] = indexOf(start.handle, "label")
        handlers[at + 1] = indexOf(end.handle, "label")
        handlers[at + 2] = indexOf(handler.handle, "label")
        handlers[at + 3] = if (type == null) 0 else interned { pool.classRef(type) }
        handlerCount++
    }

    public fun line(line: Int) {
        require(line in 0..MAX_UNSIGNED_SHORT) { "Line numbers are 0..65535: $line" }
        val here = position - codeStart
        val replaces = lineCount > sealedLines && lines[(lineCount - 1) * LINE_RECORD] == here
        if (replaces) {
            lineCount--
        }
        val at = lineCount * LINE_RECORD
        if (at + LINE_RECORD > lines.size) {
            lines = lines.grown(at + LINE_RECORD)
        }
        lines[at] = here
        lines[at + 1] = line
        lineCount++
    }

    public fun delete(
        from: Int,
        to: Int,
    ) {
        check(state == MethodState.Accepting) { "Code is edited before the method is assembled" }
        require(to <= position - codeStart) { "Deleted code ends past the method: $to" }
        require(!edits.overlapsDeleted(from, to)) { "Deleted code at offset $from overlaps code that is already deleted" }
        edits.delete(from, to)
        maxima.release(arena, codeStart, from, to, localUses)
        codeDeleted = true
    }

    public fun mark(): CodeMark {

        check(state == MethodState.Accepting) { "Marks are taken before the method is assembled" }
        check(markCount <= HANDLE_INDEX_MASK) { "More than ${HANDLE_INDEX_MASK + 1} marks in one method" }

        val at = markCount * MARK_RECORD
        if (at + MARK_RECORD > marks.size) {
            marks = marks.grown(at + MARK_RECORD)
        }
        marks[at] = position - codeStart
        marks[at + 1] = stack
        marks[at + 2] = maxStack
        marks[at + 3] = bindCount
        marks[at + 4] = frames.seal()
        marks[at + 5] = lineCount
        sealedLines = lineCount

        if (maxStack > markedPeak) {
            markedPeak = maxStack
        }
        maxStack = stack

        return CodeMark(handleOf(markCount++))
    }

    public fun offset(mark: CodeMark): Int {
        return marks[markRecord(mark)]
    }

    public fun move(
        from: CodeMark,
        to: CodeMark,
        before: CodeMark,
    ) {

        check(state == MethodState.Accepting) { "Code is edited before the method is assembled" }
        val start = markRecord(from)
        val end = markRecord(to)
        val destination = markRecord(before)
        val rangeStart = marks[start]
        val rangeEnd = marks[end]
        val at = marks[destination]
        val depth = marks[start + 1]

        require(start <= end) { "Moved code starts after it ends" }
        require(marks[end + 1] == depth) { "Moved code must leave the stack as it found it: depth $depth before, ${marks[end + 1]} after" }
        require(at <= rangeStart || at >= rangeEnd) { "Code cannot move into itself: $at" }
        for (move in 0 until moveCount) {
            val movedStart = moves[move * MOVE_RECORD]
            val movedEnd = moves[move * MOVE_RECORD + 1]
            val movedBefore = moves[move * MOVE_RECORD + 2]
            require(at <= movedStart || at >= movedEnd) { "Code cannot move into code that was moved: $at" }
            require(rangeEnd <= movedStart || rangeStart >= movedEnd) { "Moved code overlaps code that was moved: $rangeStart" }
            require(movedBefore <= rangeStart || movedBefore >= rangeEnd) { "Moved code contains where earlier code was moved to: $movedBefore" }
        }
        if (rangeStart == rangeEnd) {
            return
        }

        val slot = moveCount * MOVE_RECORD
        if (slot + MOVE_RECORD > moves.size) {
            moves = moves.grown(slot + MOVE_RECORD)
        }
        moves[slot] = rangeStart
        moves[slot + 1] = rangeEnd
        moves[slot + 2] = at
        for (column in BINDS..LINES) {
            moves[slot + COUNTS_AT_FROM + column] = marks[start + 3 + column]
            moves[slot + COUNTS_AT_TO + column] = marks[end + 3 + column]
        }
        moveCount++
        edits.move(rangeStart, rangeEnd, at)

        var peak = depth
        var record = start + MARK_RECORD
        while (record <= end) {
            peak = maxOf(peak, marks[record + 2])
            record += MARK_RECORD
        }
        val raised = marks[destination + 1] + peak - depth
        if (raised > raisedStack) {
            raisedStack = raised
        }
    }

    public fun assembledOffset(offset: Int): Int {
        check(state == MethodState.Assembled) { "Offsets settle when the method is assembled" }
        return if (edited) edits.map(offset) else offset
    }

    public fun assembledEnd(offset: Int): Int {
        check(state == MethodState.Assembled) { "Offsets settle when the method is assembled" }
        return if (edited) edits.mapEnd(offset) else offset
    }

    public fun assemble() {

        check(state == MethodState.Accepting) { "No method is accepting code" }

        try {
            for (label in 0 until labelCount) {
                check(labels[label] >= UNUSED) { "A label is branched to but never bound" }
            }
            for (handler in 0 until handlerCount) {
                val record = handler * HANDLER_RECORD
                val bound = labels[handlers[record]] >= 0 && labels[handlers[record + 1]] >= 0 && labels[handlers[record + 2]] >= 0
                check(bound) { "An exception range uses a label that was never bound" }
            }

            edited = edits.count > 0
            if (edited) {
                edit()
            }
            resolveTargets()
            val length = position - codeStart
            if (farSite != NONE) {
                throw KlaasBranchTooFarException(
                    "The branch at code offset ${withThousandsSeparators(farSite)} to offset ${withThousandsSeparators(labels[farLabel])} spans more than 32,767 bytes. " +
                        "Klaas does not widen branches; keep the method under 32,768 code bytes or split it.",
                    length,
                )
            }
            if (length > codeLimit - codeStart || length > MAX_CODE_BYTES) {
                throw KlaasMethodTooLargeException("Method code of $length bytes exceeds its limit of ${minOf(codeLimit - codeStart, MAX_CODE_BYTES)}", length)
            }
            check(length > 0) { "A method body cannot be empty" }
            assembledCodeBytes = length
            close(length)
        } catch (failure: Throwable) {
            abort()
            throw failure
        }

        state = MethodState.Assembled
        limit = 0
    }

    public fun finish() {
        if (state != MethodState.Assembled) {
            assemble()
        }
        end = position
        methodCount++
        state = MethodState.Closed
        methodSerial = NO_SERIAL
    }

    public fun abort() {
        if (!isOpen) {
            return
        }
        position = methodStart
        siteCount = methodSites
        pool.restore(poolMark)
        state = MethodState.Closed
        methodSerial = NO_SERIAL
        limit = 0
    }

    internal fun add(
        bytes: ByteArray,
        count: Int,
        fragmentSites: IntArray,
        map: IntArray,
    ) {

        val base = end
        val after = base + bytes.size
        if (after > arena.size) {
            arena = arena.grown(after)
        }
        bytes.copyInto(arena, base)

        for (fragmentSite in fragmentSites) {
            val at = base + (fragmentSite and PATCHABLE.inv())
            val holdsValue = fragmentSite and PATCHABLE != 0 && arena[at - 1].toInt() == 0x11
            if (!holdsValue) {
                putU16(arena, at, map[getU16(arena, at)])
            }
            if (relocatable) {
                recordSite(at or (fragmentSite and PATCHABLE))
            }
        }

        end = after
        position = after
        methodCount += count
    }

    private fun edit() {

        for (switch in 0 until switchCount) {
            val site = switches[switch]
            edits.padding(site + 1, site + 1 + switchPadding(site))
        }

        val largest = position + switchCount * 3
        if (largest > arena.size) {
            arena = arena.grown(largest)
        }

        val length = edits.apply(arena, codeStart, position - codeStart)
        position = codeStart + length

        if (handlerCount > handlerEnds.size) {
            handlerEnds = handlerEnds.grown(handlerCount)
        }
        for (handler in 0 until handlerCount) {
            val record = handler * HANDLER_RECORD
            val start = labels[handlers[record]]
            val endLabel = handlers[record + 1]
            val end = labels[endLabel]
            handlerEnds[handler] = if (start >= end) EMPTY_RANGE else remappedEnd(end, labelBinds[endLabel])
        }

        for (label in 0 until labelCount) {
            val offset = labels[label]
            if (offset >= 0) {
                labels[label] = remapped(offset, labelBinds[label], BINDS)
            }
        }

        farSite = NONE
        var kept = 0
        for (branch in 0 until branchCount) {
            val site = branches[branch * BRANCH_RECORD]
            val label = branches[branch * BRANCH_RECORD + 1]
            val edited = edits.edited(site)
            if (edited.deleted) {
                continue
            }
            val moved = edited.offset
            val distance = labels[label] - moved
            if (distance != distance.toShort().toInt()) {
                recordFarBranch(moved, label)
            }
            putU16(arena, codeStart + moved + 1, distance)
            branches[kept * BRANCH_RECORD] = moved
            branches[kept * BRANCH_RECORD + 1] = label
            kept++
        }
        branchCount = kept

        for (frame in 0 until frames.count) {
            frames.move(frame, remapped(frames.position(frame), frame, FRAMES))
        }
        frames.sort()

        for (line in 0 until lineCount) {
            val record = line * LINE_RECORD
            val offset = lines[record]
            lines[record] = when {
                moveCount == 0 -> edits.map(offset)
                endsMovedCode(offset, line, LINES) -> DROPPED_LINE
                else -> remappedStart(offset, line, LINES)
            }
        }
        sortLines()

        var keptTargets = 0
        for (target in 0 until targetCount) {
            val record = target * TARGET_RECORD
            val slot = targets[record] - codeStart
            val edited = edits.edited(slot)
            if (edited.deleted) {
                continue
            }
            val to = keptTargets * TARGET_RECORD
            targets[to] = codeStart + edited.offset
            targets[to + 1] = targets[record + 1]
            targets[to + 2] = targets[record + 2]
            keptTargets++
        }
        targetCount = keptTargets
        for (target in 0 until targetCount) {
            val record = target * TARGET_RECORD
            targets[record + 1] = edits.map(targets[record + 1])
        }

        var keptSites = methodSites
        for (index in methodSites until siteCount) {
            val flag = sites[index] and PATCHABLE
            val offset = (sites[index] and PATCHABLE.inv()) - codeStart
            if (offset < 0) {
                sites[keptSites++] = sites[index]
                continue
            }
            val edited = edits.edited(offset)
            if (edited.deleted) {
                continue
            }
            sites[keptSites++] = (codeStart + edited.offset) or flag
        }
        siteCount = keptSites
    }

    private fun remapped(
        offset: Int,
        order: Int,
        column: Int,
    ): Int {

        if (moveCount == 0) {
            return edits.map(offset)
        }
        if (endsMovedCode(offset, order, column)) {
            return edits.mapEnd(offset)
        }

        return remappedStart(offset, order, column)
    }

    private fun remappedStart(
        offset: Int,
        order: Int,
        column: Int,
    ): Int {

        for (move in 0 until moveCount) {
            val record = move * MOVE_RECORD
            if (moves[record] == offset && staysBefore(record, order, column)) {
                return edits.hole(moves[record], moves[record + 1])
            }
        }

        return edits.map(offset)
    }

    private fun remappedEnd(
        offset: Int,
        order: Int,
    ): Int {

        if (moveCount == 0) {
            return edits.mapEnd(offset)
        }
        if (endsMovedCode(offset, order, BINDS)) {
            return edits.mapEnd(offset)
        }

        for (move in 0 until moveCount) {
            val record = move * MOVE_RECORD
            if (moves[record] == offset) {
                return if (staysBefore(record, order, BINDS)) edits.hole(moves[record], moves[record + 1]) else edits.map(offset)
            }
        }

        return edits.mapEnd(offset)
    }

    private fun endsMovedCode(
        offset: Int,
        order: Int,
        column: Int,
    ): Boolean {
        for (move in 0 until moveCount) {
            val record = move * MOVE_RECORD
            val inside = order >= moves[record + COUNTS_AT_FROM + column] && order < moves[record + COUNTS_AT_TO + column]
            if (moves[record + 1] == offset && moves[record] < offset && inside) {
                return true
            }
        }
        return false
    }

    private fun staysBefore(
        record: Int,
        order: Int,
        column: Int,
    ): Boolean {
        return order < moves[record + COUNTS_AT_FROM + column]
    }

    private fun sortLines() {
        for (line in 1 until lineCount) {
            var at = line * LINE_RECORD
            while (at > 0 && lines[at] < lines[at - LINE_RECORD]) {
                val position = lines[at]
                val number = lines[at + 1]
                lines[at] = lines[at - LINE_RECORD]
                lines[at + 1] = lines[at - LINE_RECORD + 1]
                lines[at - LINE_RECORD] = position
                lines[at - LINE_RECORD + 1] = number
                at -= LINE_RECORD
            }
        }
    }

    private fun resolveTargets() {
        for (target in 0 until targetCount) {
            val record = target * TARGET_RECORD
            putU32(arena, targets[record], labels[targets[record + 2]] - targets[record + 1])
        }
    }

    private fun close(length: Int) {

        var stackSlots = maxOf(maxStack, markedPeak, raisedStack)
        val frameSlots = frames.maximumLocalSlots()
        var localSlots = maxOf(maxLocals, frameSlots)
        if (codeDeleted) {
            val parameterSlots = checkNotNull(method).argumentSlots + if (kind == MethodKind.Static) 0 else 1
            localSlots = maxOf(parameterSlots, localsInUse(localUses, maxLocals), frameSlots)
            if (raisedStack > peakDepth || !peakSurvives()) {
                maxima.measure(arena, codeStart, length, frames, pool)
                stackSlots = maxima.maximumStack
            }
        }
        if (stackSlots > MAX_UNSIGNED_SHORT || localSlots > MAX_UNSIGNED_SHORT) {
            throw KlaasMethodTooLargeException("A method holds at most 65,535 stack and 65,535 local slots: it needs $stackSlots and $localSlots", length)
        }

        if (frames.needsParameters(length)) {
            defineParameters()
        }

        val lineEntries = writtenLineCount(length)
        val linesName = if (lineEntries > 0) interned { pool.utf8(LINE_NUMBER_TABLE) } else 0
        val framesName = if (frames.count > 0) interned { pool.utf8(STACK_MAP_TABLE) } else 0

        val needed = 2 + handlerCount * 8 + 2 + 8 + lineEntries * 4 + 6 + frames.maximumSize()
        if (position + needed > arena.size) {
            arena = arena.grown(position + needed)
        }

        var at = position
        val handlerTable = at
        at += 2
        var written = 0
        for (handler in 0 until handlerCount) {
            val record = handler * HANDLER_RECORD
            val start = labels[handlers[record]]
            val finish = if (edited) handlerEnds[handler] else labels[handlers[record + 1]]
            val handlerStart = labels[handlers[record + 2]]
            if (start >= finish) {
                continue
            }
            check(handlerStart < length) { "The handler of the exception range at code offset $start is bound at the end of the code" }
            putU16(arena, at, start)
            putU16(arena, at + 2, finish)
            putU16(arena, at + 4, handlerStart)
            if (handlers[record + 3] == 0) {
                putU16(arena, at + 6, 0)
            } else {
                index(at + 6, handlers[record + 3])
            }
            at += 8
            written++
        }
        if (written > MAX_UNSIGNED_SHORT) {
            throw KlaasMethodTooLargeException("A method holds at most 65,535 exception table entries: it needs $written", length)
        }
        putU16(arena, handlerTable, written)

        val attributeCount = at
        at += 2
        var attributes = 0

        if (lineEntries > 0) {
            val table = at
            index(table, linesName)
            putU32(arena, table + 2, 2 + lineEntries * 4)
            putU16(arena, table + 6, lineEntries)
            at += 8
            for (line in 0 until lineCount) {
                if (lineWritten(line, length)) {
                    val record = line * LINE_RECORD
                    putU16(arena, at, lines[record])
                    putU16(arena, at + 2, lines[record + 1])
                    at += 4
                }
            }
            attributes++
        }

        if (frames.count > 0) {
            val table = at
            val after = frames.encode(arena, table + 6, length, labels)
            if (after > table + 6) {
                index(table, framesName)
                putU32(arena, table + 2, after - table - 6)
                at = after
                attributes++
                if (relocatable) {
                    for (objectSite in 0 until frames.objectSiteCount) {
                        recordSite(frames.objectSites[objectSite])
                    }
                }
            }
        }

        putU16(arena, attributeCount, attributes)
        putU32(arena, methodStart + 10, at - methodStart - 14)
        putU16(arena, methodStart + 14, stackSlots)
        putU16(arena, methodStart + 16, localSlots)
        putU32(arena, methodStart + 18, length)
        position = at
    }

    private fun writtenLineCount(length: Int): Int {
        var written = 0
        for (line in 0 until lineCount) {
            if (lineWritten(line, length)) {
                written++
            }
        }
        return written
    }

    private fun lineWritten(
        line: Int,
        length: Int,
    ): Boolean {
        val record = line * LINE_RECORD
        val superseded = line + 1 < lineCount && lines[record + LINE_RECORD] == lines[record]
        return !superseded && lines[record] < length
    }

    private fun defineParameters() {

        val method = checkNotNull(method)
        parameterTypes.clear()
        if (kind != MethodKind.Static) {
            parameterTypes.add(frameType(method.owner))
        }

        for (parameter in method.parameters) {
            val type = when (parameter) {
                is ReferenceType -> frameType(parameter)
                JvmType.Long -> FrameType.Long
                JvmType.Float -> FrameType.Float
                JvmType.Double -> FrameType.Double
                else -> FrameType.Int
            }
            parameterTypes.add(type)
        }

        frames.defineParameters(parameterTypes.types, parameterTypes.size)
    }

    private fun useLocal(topSlot: Int) {
        if (topSlot >= maxLocals) {
            raiseLocals(topSlot)
        }
        localUses[topSlot]++
    }

    private fun raiseLocals(topSlot: Int) {
        maxLocals = topSlot + 1
        if (topSlot >= localUses.size) {
            localUses = localUses.grown(topSlot + 1)
        }
    }

    private fun wideVariable(
        opcode: Int,
        local: Int,
        slots: Int,
        change: Int,
    ) {
        require(local >= 0 && local <= MAX_UNSIGNED_SHORT - slots) { "Local $local cannot be encoded" }
        val at = reserve(4)
        arena[at] = 0xC4.toByte()
        arena[at + 1] = opcode.toByte()
        putU16(arena, at + 2, local)
        changeStack(change)
    }

    private inline fun interned(intern: () -> Int): Int {
        try {
            return intern()
        } catch (full: KlaasClassFullException) {
            abort()
            throw full
        }
    }

    private fun fieldIndex(field: JvmField): Int {
        return interned { pool.fieldRef(field) }
    }

    private fun methodIndex(method: JvmMethod): Int {
        return interned { pool.methodRef(method) }
    }

    private fun classIndex(type: ReferenceType): Int {
        return interned { pool.classRef(type) }
    }

    private fun stringIndex(value: String): Int {
        return interned { pool.string(value) }
    }

    private fun emit1(
        opcode: Int,
        change: Int,
    ) {
        val at = reserve(1)
        arena[at] = opcode.toByte()
        changeStack(change)
    }

    private fun emit2(
        opcode: Int,
        operand: Int,
        change: Int,
    ) {
        val at = reserve(2)
        val arena = arena
        arena[at] = opcode.toByte()
        arena[at + 1] = operand.toByte()
        changeStack(change)
    }

    private fun emit3(
        opcode: Int,
        operand: Int,
        change: Int,
    ) {
        val at = reserve(3)
        val arena = arena
        arena[at] = opcode.toByte()
        arena[at + 1] = (operand ushr 8).toByte()
        arena[at + 2] = operand.toByte()
        changeStack(change)
    }

    private fun emitMember(
        opcode: Int,
        index: Int,
        change: Int,
    ) {
        emit3(opcode, index, change)
        if (relocatable) {
            recordSite(position - 2)
        }
    }

    private fun index(
        at: Int,
        index: Int,
    ) {
        putU16(arena, at, index)
        if (relocatable) {
            recordSite(at)
        }
    }

    private fun recordSite(at: Int) {
        if (siteCount == sites.size) {
            sites = sites.grown(siteCount + 1)
        }
        sites[siteCount++] = at
    }

    private fun branchTo(
        opcode: Int,
        label: Label,
    ) {

        val id = indexOf(label.handle, "label")
        val at = reserve(3)
        val site = at - codeStart
        arena[at] = opcode.toByte()

        val labelState = labels[id]
        if (labelState >= 0) {
            val distance = labelState - site
            if (distance < Short.MIN_VALUE) {
                recordFarBranch(site, id)
            }
            putU16(arena, at + 1, distance)
        } else {
            var link = if (labelState == UNUSED || labelState == TARGETED) 0 else site + labelState + 2
            if (link > Short.MAX_VALUE) {
                recordFarBranch(site - link, id)
                link = 0
            }
            putU16(arena, at + 1, link)
            labels[id] = -(site + 2)
        }

        val record = branchCount * BRANCH_RECORD
        if (record + BRANCH_RECORD > branches.size) {
            branches = branches.grown(record + BRANCH_RECORD)
        }
        branches[record] = site
        branches[record + 1] = id
        branchCount++
    }

    private fun target(
        slot: Int,
        site: Int,
        label: Label,
    ) {
        val id = indexOf(label.handle, "label")
        val at = targetCount * TARGET_RECORD
        if (at + TARGET_RECORD > targets.size) {
            targets = targets.grown(at + TARGET_RECORD)
        }
        targets[at] = slot
        targets[at + 1] = site
        targets[at + 2] = id
        targetCount++
        if (labels[id] == UNUSED) {
            labels[id] = TARGETED
        }
    }

    private fun recordSwitch(site: Int) {
        if (switchCount == switches.size) {
            switches = switches.grown(switchCount + 1)
        }
        switches[switchCount++] = site
        stack = 0
        terminatorEnd = position
    }

    private fun changeStack(change: Int) {
        val depth = stack + change
        stack = depth
        if (depth >= maxStack) {
            maxStack = depth
            if (depth >= peakDepth) {
                reachPeak(depth, position - codeStart - 1)
            }
        }
    }

    private fun reachPeak(
        depth: Int,
        site: Int,
    ) {
        if (depth > peakDepth) {
            peakDepth = depth
            firstPeakSite = site
        }
        lastPeakSite = site
    }

    private fun peakSurvives(): Boolean {
        return siteSurvives(firstPeakSite) || siteSurvives(lastPeakSite)
    }

    private fun siteSurvives(site: Int): Boolean {
        if (site == FRAME_SITE) {
            return true
        }
        if (edits.edited(site).deleted) {
            return false
        }
        for (move in 0 until moveCount) {
            val record = move * MOVE_RECORD
            if (site >= moves[record] && site < moves[record + 1]) {
                return false
            }
        }
        return true
    }

    private fun recordFarBranch(
        site: Int,
        label: Int,
    ) {
        if (farSite == NONE) {
            farSite = site
            farLabel = label
        }
    }

    private fun withThousandsSeparators(value: Int): String {
        val digits = value.toString()
        val builder = StringBuilder()
        for (index in digits.indices) {
            if (index > 0 && (digits.length - index) % 3 == 0) {
                builder.append(',')
            }
            builder.append(digits[index])
        }
        return builder.toString()
    }

    private fun setStackDepth(depth: Int) {
        stack = depth
        if (depth >= maxStack) {
            maxStack = depth
            if (depth >= peakDepth) {
                reachPeak(depth, FRAME_SITE)
            }
        }
    }

    private fun markRecord(mark: CodeMark): Int {
        return indexOf(mark.handle, "mark") * MARK_RECORD
    }

    private fun handleOf(index: Int): Long {
        return (methodSerial shl HANDLE_INDEX_BITS) or index.toLong()
    }

    private fun indexOf(
        handle: Long,
        what: String,
    ): Int {
        if (handle ushr HANDLE_INDEX_BITS != methodSerial) {
            throw foreignHandle(what)
        }
        return (handle and HANDLE_INDEX_MASK.toLong()).toInt()
    }

    private fun foreignHandle(what: String): IllegalArgumentException {
        return IllegalArgumentException("The $what belongs to another method")
    }

    private fun nextSerial(): Long {
        if (serial == serialBlockEnd) {
            serial = serialBlocks.fetchAndAdd(SERIAL_BLOCK)
            serialBlockEnd = serial + SERIAL_BLOCK
        }
        return serial++
    }

    private fun opcode(value: Int) {
        val at = reserve(1)
        arena[at] = value.toByte()
    }

    private fun reserve(count: Int): Int {
        val at = position
        val after = at + count
        if (after > limit) {
            overflow(after)
        }
        position = after
        return at
    }

    private fun overflow(after: Int) {

        check(state == MethodState.Accepting) { "No method is accepting code" }
        if (after > codeLimit) {
            val allowed = codeLimit - codeStart
            abort()
            throw KlaasMethodTooLargeException("Method code exceeds its limit of $allowed bytes", null)
        }

        arena = arena.grown(after)
        limit = minOf(arena.size, codeLimit)
    }

    private companion object {
        const val HEADER = 22
        const val UNUSED = -1
        const val NONE = -1
        const val FRAME_SITE = -1
        const val NO_SERIAL = -1L
        const val TARGETED = Int.MIN_VALUE
        const val EMPTY_RANGE = Int.MIN_VALUE
        const val DROPPED_LINE = Int.MAX_VALUE
        const val PATCHABLE = 1 shl 30
        const val TARGET_RECORD = 3
        const val BRANCH_RECORD = 2
        const val MARK_RECORD = 6
        const val MOVE_RECORD = 9
        const val COUNTS_AT_FROM = 3
        const val COUNTS_AT_TO = 6
        const val BINDS = 0
        const val FRAMES = 1
        const val LINES = 2
        const val HANDLER_RECORD = 4
        const val LINE_RECORD = 2
        const val HANDLE_INDEX_BITS = 20
        const val HANDLE_INDEX_MASK = (1 shl HANDLE_INDEX_BITS) - 1
        const val SERIAL_BLOCK = 1L shl 16
        const val MAX_INVOKE_INTERFACE_COUNT = 255
        const val ONE_FLOAT = 0x3F800000
        const val TWO_FLOAT = 0x40000000
        const val ONE_DOUBLE = 0x3FF0000000000000L
        const val CODE = "Code"
        const val LINE_NUMBER_TABLE = "LineNumberTable"
        const val STACK_MAP_TABLE = "StackMapTable"
    }
}
