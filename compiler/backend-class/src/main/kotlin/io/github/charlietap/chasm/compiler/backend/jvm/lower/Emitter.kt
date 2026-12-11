package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.abi.DOUBLE_TO_RAW_LONG_BITS
import io.github.charlietap.chasm.compiler.backend.abi.FLOAT_TO_RAW_INT_BITS
import io.github.charlietap.chasm.compiler.backend.abi.INT_BITS_TO_FLOAT
import io.github.charlietap.chasm.compiler.backend.abi.LONG_BITS_TO_DOUBLE
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.OBJECT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.RuntimeField
import io.github.charlietap.chasm.compiler.backend.analysis.hasBit
import io.github.charlietap.chasm.compiler.backend.analysis.setBit
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder
import io.github.charlietap.chasm.compiler.backend.jvm.ClassSymbols
import io.github.charlietap.chasm.compiler.backend.jvm.size.BRANCH_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.DOUBLE_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.FIELD_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.FLOAT_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.GOTO_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.INCREMENT_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.NEW_ARRAY_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.STRING_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.TERMINATOR_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.TYPE_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.VAR_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.size.intUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.invokeUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.longUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.lookupSwitchUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.operandlessUnits
import io.github.charlietap.chasm.compiler.backend.jvm.size.tableSwitchUnits
import io.github.charlietap.chasm.runtime.diagnostic.SiteAccess
import io.github.charlietap.klaas.CodeEmitter
import io.github.charlietap.klaas.CodeMark
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.FrameType
import io.github.charlietap.klaas.FrameTypes
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.IntPatch
import io.github.charlietap.klaas.JvmType
import io.github.charlietap.klaas.Label
import io.github.charlietap.klaas.LabelTable
import io.github.charlietap.klaas.LocalKind
import io.github.charlietap.klaas.PrimitiveType
import io.github.charlietap.klaas.Locals as LocalLayout

internal class Emitter(
    private val code: CodeEmitter,
    private val symbols: ClassSymbols,
    private val layout: LocalLayout,
    private val candidates: StoreCandidates = StoreCandidates(),
    private val siteRecorder: SiteRecorder? = null,
) {

    var dexUnits = 0
        private set

    val codeBytes: Int
        get() {
            return code.codeBytes
        }

    private val readLocals = LocalSet()
    private val deadLocals = LocalSet()
    private val recentStarts = IntArray(RECENT)
    private val recentProducers = Array(RECENT) { Producer.Other }
    private val recentUnits = IntArray(RECENT)
    private val recentFirstCandidates = IntArray(RECENT)
    private var recentNewest = 0
    private var recentCount = 0
    private var terminated = false

    init {
        candidates.clear()
    }

    fun label(): Label {
        return code.label()
    }

    fun place(label: Label) {
        code.bind(label)
        code.frame(layout)
        labelled()
    }

    fun place(
        label: Label,
        stack: FrameType,
    ) {
        code.bind(label)
        code.frame(layout, stack)
        labelled()
    }

    fun place(
        label: Label,
        stack: FrameTypes,
    ) {
        code.bind(label)
        code.frame(layout, stack)
        labelled()
    }

    fun place(
        label: Label,
        locals: LocalLayout,
    ) {
        code.bind(label)
        code.frame(locals)
        labelled()
    }

    fun placeWithoutFrame(label: Label) {
        code.bind(label)
        labelled()
    }

    fun frameType(descriptor: String): FrameType {
        return symbols.frameType(code, descriptor)
    }

    fun fallsThrough(): Boolean {
        return !terminated
    }

    fun enterSiteScope(
        position: Int,
        fusedPart: Int = 0,
    ) {
        siteRecorder?.enterScope(position, fusedPart)
    }

    fun recordSiteAccess(access: SiteAccess) {
        siteRecorder?.recordAccess(access)
    }

    fun insn(instruction: Instruction) {

        if (siteRecorder != null && siteRecorder.scopeAwaitingSite && canThrow(instruction)) {
            markSite()
        }

        val producer = producer(instruction)
        if (producer == Producer.Other) {
            startedOutsidePatterns(operandlessUnits(instruction.opcode))
        } else {
            started(producer, operandlessUnits(instruction.opcode))
        }
        code.instruction(instruction)
    }

    fun load(
        kind: LocalKind,
        local: Int,
    ) {
        started(if (kind == LocalKind.Reference) Producer.ReferenceLoad else Producer.NumericLoad, VAR_UNITS)
        code.load(kind, local)
        readLocals.add(local)
    }

    fun store(
        kind: LocalKind,
        local: Int,
    ) {

        if (recentCount > 0 && recentProducers[recentNewest].storedDirectly) {
            val valueSlot = recentNewest
            val valueStart = recentStarts[valueSlot]
            val firstNested = candidates.count
            val units = VAR_UNITS + recentUnits[valueSlot]
            instructionStarted(VAR_UNITS)
            code.store(kind, local)
            recentProducers[valueSlot] = Producer.StoredValue
            recentUnits[valueSlot] = 0
            recentFirstCandidates[valueSlot] = firstNested
            candidates.add(valueStart, code.codeBytes, local, units, firstNested)
            return
        }

        val valueAge = removableValueAge()
        if (valueAge == null) {
            startedOutsidePatterns(VAR_UNITS)
            code.store(kind, local)
            return
        }

        val valueSlot = recent(valueAge)
        var units = VAR_UNITS
        var firstNested = candidates.count
        for (age in 0..valueAge) {
            val slot = recent(age)
            if (recentProducers[slot] == Producer.StoredValue) {
                firstNested = recentFirstCandidates[slot]
            } else {
                units += recentUnits[slot]
            }
        }

        val valueStart = recentStarts[valueSlot]
        instructionStarted(VAR_UNITS)
        code.store(kind, local)
        recentNewest = valueSlot
        recentCount -= valueAge
        recentProducers[valueSlot] = Producer.StoredValue
        recentUnits[valueSlot] = 0
        recentFirstCandidates[valueSlot] = firstNested
        candidates.add(valueStart, code.codeBytes, local, units, firstNested)
    }

    fun increment(
        local: Int,
        amount: Int,
    ) {
        startedOutsidePatterns(INCREMENT_UNITS)
        code.increment(local, amount)
        readLocals.add(local)
    }

    fun int(value: Int) {
        started(Producer.Constant, intUnits(value))
        code.const(value)
    }

    fun long(value: Long) {
        started(Producer.Constant, longUnits(value))
        code.const(value)
    }

    fun float(bits: Int) {
        if (Float.fromBits(bits).isNaN()) {
            int(bits)
            invokeStatic(INT_BITS_TO_FLOAT)
            return
        }
        started(Producer.Constant, FLOAT_UNITS)
        code.constFloatBits(bits)
    }

    fun double(bits: Long) {
        if (Double.fromBits(bits).isNaN()) {
            long(bits)
            invokeStatic(LONG_BITS_TO_DOUBLE)
            return
        }
        started(Producer.Constant, DOUBLE_UNITS)
        code.constDoubleBits(bits)
    }

    fun string(value: String) {
        started(Producer.Constant, STRING_UNITS)
        code.const(value)
    }

    fun invokeStatic(method: MethodRef) {
        if (method.isBitCast()) {
            started(Producer.BitCast, invokeUnits(method.returns))
        } else {
            markSite()
            startedOutsidePatterns(invokeUnits(method.returns))
        }
        code.invokeStatic(symbols.method(method))
    }

    fun invokeVirtual(method: MethodRef) {
        markSite()
        startedOutsidePatterns(invokeUnits(method.returns))
        code.invokeVirtual(symbols.method(method))
    }

    fun invokeInterface(method: MethodRef) {
        markSite()
        startedOutsidePatterns(invokeUnits(method.returns))
        code.invokeInterface(symbols.interfaceMethod(method))
    }

    fun invokeSpecial(method: MethodRef) {
        markSite()
        startedOutsidePatterns(invokeUnits(method.returns))
        code.invokeSpecial(symbols.method(method))
    }

    fun initializeThis(constructor: MethodRef) {
        markSite()
        startedOutsidePatterns(invokeUnits(constructor.returns))
        code.initializeThis(symbols.method(constructor))
    }

    fun getField(field: RuntimeField) {
        markSite()
        startedOutsidePatterns(FIELD_UNITS)
        code.getField(symbols.field(field))
    }

    fun putField(field: RuntimeField) {
        markSite()
        startedOutsidePatterns(FIELD_UNITS)
        code.putField(symbols.field(field))
    }

    fun getStatic(field: RuntimeField) {
        markSite()
        startedOutsidePatterns(FIELD_UNITS)
        code.getStatic(symbols.field(field))
    }

    fun putStatic(field: RuntimeField) {
        markSite()
        startedOutsidePatterns(FIELD_UNITS)
        code.putStatic(symbols.field(field))
    }

    fun new(type: String) {
        markSite()
        startedOutsidePatterns(TYPE_UNITS)
        code.new(symbols.classType(type))
    }

    fun checkCast(type: String) {
        markSite()
        startedOutsidePatterns(TYPE_UNITS)
        code.checkCast(symbols.type(type))
    }

    fun instanceOf(type: String) {
        markSite()
        startedOutsidePatterns(TYPE_UNITS)
        code.instanceOf(symbols.type(type))
    }

    fun newLongArray() {
        markSite()
        newArray(JvmType.Long)
    }

    fun newArray(element: PrimitiveType) {
        markSite()
        startedOutsidePatterns(NEW_ARRAY_UNITS)
        code.newArray(element)
    }

    fun newObjectArray() {
        markSite()
        newArray(OBJECT_TYPE)
    }

    fun newArray(element: String) {
        markSite()
        startedOutsidePatterns(TYPE_UNITS)
        code.newArray(symbols.type(element))
    }

    fun goto(label: Label) {
        startedOutsidePatterns(GOTO_UNITS)
        code.goto(label)
        terminated = true
    }

    fun branch(
        condition: Condition,
        label: Label,
    ) {
        startedOutsidePatterns(BRANCH_UNITS)
        code.branch(condition, label)
    }

    fun tableSwitch(
        minimum: Int,
        default: Label,
        targets: LabelTable,
    ) {
        startedOutsidePatterns(tableSwitchUnits(targets.size))
        code.tableSwitch(minimum, default, targets)
        terminated = true
    }

    fun lookupSwitch(
        default: Label,
        keys: IntArray,
        targets: LabelTable,
    ) {
        startedOutsidePatterns(lookupSwitchUnits(targets.size))
        code.lookupSwitch(default, keys, targets)
        terminated = true
    }

    fun returnVoid() {
        startedOutsidePatterns(TERMINATOR_UNITS)
        code.returnVoid()
        terminated = true
    }

    fun returnValue(kind: LocalKind) {
        startedOutsidePatterns(TERMINATOR_UNITS)
        code.returnValue(kind)
        terminated = true
    }

    fun throwValue() {
        markSite()
        startedOutsidePatterns(TERMINATOR_UNITS)
        code.throwValue()
        terminated = true
    }

    fun tryCatch(
        start: Label,
        end: Label,
        handler: Label,
        type: String?,
    ) {
        code.tryCatch(start, end, handler, if (type == null) null else symbols.classType(type))
    }

    fun patchableInt(provisional: Int): IntPatch {
        started(Producer.Constant, intUnits(provisional))
        return code.patchableInt()
    }

    fun patchInt(
        patch: IntPatch,
        provisional: Int,
        value: Int,
    ) {
        code.patch(patch, value)
        dexUnits += intUnits(value) - intUnits(provisional)
    }

    fun mark(): CodeMark {
        recentCount = 0
        return code.mark()
    }

    fun moveBefore(
        from: CodeMark,
        before: CodeMark,
    ) {
        code.move(from, code.mark(), before)
    }

    fun reads(local: Int): Boolean {
        return local in readLocals
    }

    fun dead(local: Int) {
        deadLocals.add(local)
    }

    fun isDead(local: Int): Boolean {
        return local in deadLocals
    }

    fun removeDeadStores(firstLocalAfterParameters: Int) {

        val count = candidates.count
        for (candidate in 0 until count) {
            val local = candidates.local(candidate)
            val dead = local >= firstLocalAfterParameters && local !in readLocals
            candidates.decide(candidate, if (dead && candidates.nestedRemoved(candidate)) StoreFate.Removed else StoreFate.Kept)
        }

        var enclosingFirst = count
        for (candidate in count - 1 downTo 0) {
            if (candidate >= enclosingFirst) {
                candidates.decide(candidate, StoreFate.Enclosed)
            } else if (candidates.fate(candidate) == StoreFate.Removed) {
                enclosingFirst = candidates.firstNested(candidate)
            }
        }

        for (candidate in 0 until count) {
            val fate = candidates.fate(candidate)
            if (fate == StoreFate.Kept) {
                continue
            }
            if (fate == StoreFate.Removed) {
                code.delete(candidates.valueStart(candidate), candidates.storeEnd(candidate))
            }
            dexUnits -= candidates.units(candidate)
            deadLocals.add(candidates.local(candidate))
        }
    }

    fun finishFrame(types: FrameTypes) {
        code.define(layout, types)
    }

    private fun labelled() {
        recentCount = 0
        terminated = false
    }

    private fun started(
        producer: Producer,
        units: Int,
    ) {
        instructionStarted(units)
        val newest = if (recentNewest == RECENT - 1) 0 else recentNewest + 1
        recentNewest = newest
        recentStarts[newest] = code.codeBytes
        recentProducers[newest] = producer
        recentUnits[newest] = units
        if (recentCount < RECENT) {
            recentCount++
        }
    }

    private fun startedOutsidePatterns(units: Int) {
        instructionStarted(units)
        recentCount = 0
    }

    private fun markSite() {
        val line = siteRecorder?.recordSite() ?: SiteRecorder.NO_LINE
        if (line != SiteRecorder.NO_LINE) {
            code.line(line)
            recentCount = 0
        }
    }

    private fun instructionStarted(units: Int) {
        dexUnits += units
        terminated = false
    }

    private fun removableValueAge(): Int? {
        val produced = producerAge(0) ?: return null
        return when (recentProducers[recent(produced)]) {
            Producer.Constant, Producer.NumericLoad, Producer.ReferenceLoad, Producer.Duplicate -> produced
            Producer.BitCast -> bitCastOperandAge(produced + 1)
            else -> null
        }
    }

    private fun bitCastOperandAge(from: Int): Int? {

        val operand = producerAge(from) ?: return null
        return when (recentProducers[recent(operand)]) {
            Producer.NumericLoad -> operand
            Producer.Narrowing -> {
                val load = producerAge(operand + 1) ?: return null
                if (recentProducers[recent(load)] == Producer.NumericLoad) load else null
            }
            else -> null
        }
    }

    private fun producerAge(from: Int): Int? {
        for (age in from until recentCount) {
            if (recentProducers[recent(age)] != Producer.StoredValue) {
                return age
            }
        }
        return null
    }

    private fun recent(age: Int): Int {
        val slot = recentNewest - age
        return if (slot < 0) slot + RECENT else slot
    }

    private fun producer(instruction: Instruction): Producer {
        return when (instruction) {
            Instruction.PushNull -> Producer.Constant
            Instruction.Dup, Instruction.Dup2 -> Producer.Duplicate
            Instruction.LongToInt, Instruction.IntToLong -> Producer.Narrowing
            else -> Producer.Other
        }
    }

    private fun canThrow(instruction: Instruction): Boolean {
        return when (instruction) {
            Instruction.ArrayLoadInt,
            Instruction.ArrayLoadLong,
            Instruction.ArrayLoadFloat,
            Instruction.ArrayLoadDouble,
            Instruction.ArrayLoadReference,
            Instruction.ArrayLoadByte,
            Instruction.ArrayLoadChar,
            Instruction.ArrayLoadShort,
            Instruction.ArrayStoreInt,
            Instruction.ArrayStoreLong,
            Instruction.ArrayStoreFloat,
            Instruction.ArrayStoreDouble,
            Instruction.ArrayStoreReference,
            Instruction.ArrayStoreByte,
            Instruction.ArrayStoreChar,
            Instruction.ArrayStoreShort,
            Instruction.ArrayLength,
            Instruction.DivInt,
            Instruction.RemInt,
            Instruction.DivLong,
            Instruction.RemLong,
            Instruction.MonitorEnter,
            Instruction.MonitorExit,
            -> true
            else -> false
        }
    }

    private enum class Producer(
        val storedDirectly: Boolean,
    ) {
        Other(false),
        Constant(true),
        NumericLoad(true),
        ReferenceLoad(true),
        Duplicate(true),
        Narrowing(false),
        BitCast(false),
        StoredValue(false),
    }

    private companion object {
        const val RECENT = 8
    }
}

private fun MethodRef.isBitCast(): Boolean {
    return this == INT_BITS_TO_FLOAT || this == FLOAT_TO_RAW_INT_BITS || this == LONG_BITS_TO_DOUBLE || this == DOUBLE_TO_RAW_LONG_BITS
}

internal enum class StoreFate {
    Kept,
    Removed,
    Enclosed,
}

internal class StoreCandidates {

    var count = 0
        private set

    private var records = IntArray(RECORD * INITIAL_CAPACITY)

    private var fates = Array(INITIAL_CAPACITY) { StoreFate.Kept }

    fun clear() {
        count = 0
    }

    fun add(
        valueStart: Int,
        storeEnd: Int,
        local: Int,
        units: Int,
        firstNested: Int,
    ) {

        val at = count * RECORD
        if (at + RECORD > records.size) {
            records = records.copyOf(records.size * 2)
            fates = Array(fates.size * 2) { StoreFate.Kept }
        }

        records[at] = valueStart
        records[at + 1] = storeEnd
        records[at + 2] = local
        records[at + 3] = units
        records[at + 4] = firstNested
        count++
    }

    fun firstNested(candidate: Int): Int {
        return records[candidate * RECORD + 4]
    }

    fun nestedRemoved(candidate: Int): Boolean {
        for (nested in firstNested(candidate) until candidate) {
            if (fates[nested] != StoreFate.Removed) {
                return false
            }
        }
        return true
    }

    fun decide(
        candidate: Int,
        fate: StoreFate,
    ) {
        fates[candidate] = fate
    }

    fun fate(candidate: Int): StoreFate {
        return fates[candidate]
    }

    fun valueStart(candidate: Int): Int {
        return records[candidate * RECORD]
    }

    fun storeEnd(candidate: Int): Int {
        return records[candidate * RECORD + 1]
    }

    fun local(candidate: Int): Int {
        return records[candidate * RECORD + 2]
    }

    fun units(candidate: Int): Int {
        return records[candidate * RECORD + 3]
    }

    private companion object {
        const val RECORD = 5
        const val INITIAL_CAPACITY = 16
    }
}

private class LocalSet {

    private var words = LongArray(1)

    fun add(local: Int) {

        val word = local ushr 6
        if (word >= words.size) {
            words = words.copyOf(maxOf(word + 1, words.size * 2))
        }

        words.setBit(local)
    }

    operator fun contains(local: Int): Boolean {
        return local ushr 6 < words.size && words.hasBit(local)
    }
}
