package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.InstructionIndex
import io.github.charlietap.chasm.cir.ReferenceType
import io.github.charlietap.chasm.compiler.backend.abi.FUEL_AND_INTERRUPT_CHECK
import io.github.charlietap.chasm.compiler.backend.abi.FUEL_CHECK
import io.github.charlietap.chasm.compiler.backend.abi.INTERRUPT_CHECK
import io.github.charlietap.chasm.compiler.backend.analysis.form.Operand
import io.github.charlietap.chasm.compiler.backend.analysis.form.immediate
import io.github.charlietap.chasm.compiler.backend.analysis.form.operands
import io.github.charlietap.chasm.compiler.backend.analysis.form.slot
import io.github.charlietap.klaas.Condition
import io.github.charlietap.klaas.Instruction
import io.github.charlietap.klaas.Label
import io.github.charlietap.klaas.LocalKind

internal fun lowerAdminInstruction(
    instruction: AdminInstruction,
    context: LowerContext,
) {
    when (instruction) {
        is AdminInstruction.EndFunction -> context.ret()
        AdminInstruction.Checkpoint -> context.checkpoint()
        is AdminInstruction.CopySlot -> context.copyToSlot(instruction.destinationSlot, slot(instruction.sourceSlot))
        is AdminInstruction.CopySlots -> context.parallelCopy(instruction.sourceSlots.map(::slot), instruction.destinationSlots.asList())
        is AdminInstruction.CopySlotSequence -> instruction.sourceSlots.indices.forEach { index ->
            context.copyToSlot(instruction.destinationSlots[index], slot(instruction.sourceSlots[index]))
        }
        is AdminInstruction.Jump -> context.jump(instruction.target)
        is AdminInstruction.JumpCopies -> {
            context.transfer(instruction.operands.operands(), instruction.operands.destinationSlotBase)
            context.jump(instruction.target)
        }
        is AdminInstruction.JumpIfI -> if (instruction.operand != 0L) context.jump(instruction.target)
        is AdminInstruction.JumpIfZeroI -> if (instruction.operand == 0L) context.jump(instruction.target)
        is AdminInstruction.JumpIfS -> context.branchOnInt(slot(instruction.operandSlot), zero = false, context.label(instruction.target))
        is AdminInstruction.JumpIfZeroS -> context.branchOnInt(slot(instruction.operandSlot), zero = true, context.label(instruction.target))
        is AdminInstruction.JumpIfCopyI -> if (instruction.operand != 0L) {
            context.copyToSlot(instruction.destinationSlot, slot(instruction.sourceSlot))
            context.jump(instruction.target)
        }
        is AdminInstruction.JumpIfCopyS -> {
            val skip = context.emit.label()
            context.branchOnInt(slot(instruction.operandSlot), zero = true, skip)
            context.copyToSlot(instruction.destinationSlot, slot(instruction.sourceSlot))
            context.jump(instruction.target)
            context.emit.place(skip)
        }
        is AdminInstruction.JumpIfCondition -> context.lowerCondition(instruction.condition, holds = true, context.label(instruction.target))
        is AdminInstruction.JumpIfConditionMismatch ->
            context.lowerCondition(instruction.condition, holds = false, context.label(instruction.target))
        is AdminInstruction.JumpTableS -> context.jumpTable(instruction.operandSlot, instruction.targets)
        is AdminInstruction.JumpOnNullI -> context.branchOnNull(immediate(instruction.operand), isNull = true, context.label(instruction.target))
        is AdminInstruction.JumpOnNullS -> context.branchOnNull(slot(instruction.operandSlot), isNull = true, context.label(instruction.target))
        is AdminInstruction.JumpOnNonNullI -> context.branchOnNull(immediate(instruction.operand), isNull = false, context.label(instruction.target))
        is AdminInstruction.JumpOnNonNullS -> context.branchOnNull(slot(instruction.operandSlot), isNull = false, context.label(instruction.target))
        is AdminInstruction.JumpOnCastI -> context.castBranch(immediate(instruction.operand), instruction.typeTest, matches = true, instruction.target)
        is AdminInstruction.JumpOnCastS -> context.castBranch(slot(instruction.operandSlot), instruction.typeTest, matches = true, instruction.target)
        is AdminInstruction.JumpOnCastFailI ->
            context.castBranch(immediate(instruction.operand), instruction.typeTest, matches = false, instruction.target)
        is AdminInstruction.JumpOnCastFailS ->
            context.castBranch(slot(instruction.operandSlot), instruction.typeTest, matches = false, instruction.target)
    }
}

private fun LowerContext.jump(
    target: InstructionIndex,
) = emit.goto(label(target))

private fun LowerContext.checkpoint() {
    val options = module.options
    val check = when {
        options.meterFuel && options.interruptible -> FUEL_AND_INTERRUPT_CHECK
        options.meterFuel -> FUEL_CHECK
        options.interruptible -> INTERRUPT_CHECK
        else -> return
    }
    pushContext()
    emit.invokeStatic(check)
}

private fun LowerContext.jumpTable(
    operandSlot: Int,
    targets: IntArray,
) {
    val default = label(targets.last())
    if (targets.size == 1) return emit.goto(default)
    val cases = targets.size - 1
    val chunk = chunk
    val outside = if (chunk == null) 0 else targets.count { it !in chunk }
    if (cases > LARGE_JUMP_TABLE || outside > module.profile.limits.chunkTableExits) return largeJumpTable(operandSlot, targets)
    pushInt(Operand.Slot(operandSlot))
    emit.tableSwitch(0, default, labelTable(cases) { index -> label(targets[index]) })
}

private fun LowerContext.largeJumpTable(
    operandSlot: Int,
    targets: IntArray,
) {

    val default = label(targets.last())
    val cases = targets.size - 1
    val chunk = chunk
    val distinctTargets = targets.copyOf(cases).distinct()
    val (targetsInChunk, targetsOutsideChunk) = if (chunk == null) {
        distinctTargets to emptyList()
    } else {
        distinctTargets.partition { position -> position in chunk }
    }
    val switchTargets = targetsInChunk + targetsOutsideChunk
    val switchKeys = HashMap<Int, Int>(switchTargets.size * 2)
    switchTargets.forEachIndexed { key, position -> switchKeys[position] = key }

    pushInt(Operand.Slot(operandSlot))
    emit.store(LocalKind.Int, locals.scratchInt)
    flipped { emit.load(LocalKind.Int, locals.scratchInt) }
    emit.int(cases xor Int.MIN_VALUE)
    emit.branch(Condition.IntNotLess, default)

    val caseEntries = LongArray(cases) { index ->
        val target = targets[index]
        (target.toLong() shl TARGET_POSITION_SHIFT) or switchKeys.getValue(target).toLong()
    }
    pushLongs(caseEntries)
    emit.load(LocalKind.Int, locals.scratchInt)
    emit.insn(Instruction.ArrayLoadLong)
    if (chunk == null || targetsOutsideChunk.isEmpty()) {
        emit.insn(Instruction.LongToInt)
        emit.tableSwitch(0, default, labelTable(targetsInChunk.size) { key -> label(switchTargets[key]) })
        return
    }

    emit.store(LocalKind.Long, locals.scratchLong(0))
    if (targetsInChunk.isNotEmpty()) {
        val elsewhere = emit.label()
        emit.load(LocalKind.Long, locals.scratchLong(0))
        emit.insn(Instruction.LongToInt)
        emit.tableSwitch(0, elsewhere, labelTable(targetsInChunk.size) { key -> label(switchTargets[key]) })
        emit.place(elsewhere)
    }

    emit.int(Chunk.DYNAMIC_EXIT_BASE)
    emit.load(LocalKind.Long, locals.scratchLong(0))
    emit.int(TARGET_POSITION_SHIFT)
    emit.insn(Instruction.UshrLong)
    emit.insn(Instruction.LongToInt)
    emit.insn(Instruction.SubInt)
    emit.store(LocalKind.Int, locals.exitPosition)
    emit.goto(chunk.spill)

    chunk.leavesAnywhere = true
    chunk.dynamicExits += targetsOutsideChunk
}

private const val LARGE_JUMP_TABLE = 1_024

private const val TARGET_POSITION_SHIFT = 32

private fun LowerContext.castBranch(
    reference: Operand,
    type: ReferenceType,
    matches: Boolean,
    target: InstructionIndex,
) {

    if (matches) {
        return branchOnType(reference, type, label(target))
    }

    val matched = emit.label()
    branchOnType(reference, type, matched)
    emit.goto(label(target))
    emit.place(matched)
}

internal fun LowerContext.branchTo(
    label: Label,
) = emit.goto(label)
