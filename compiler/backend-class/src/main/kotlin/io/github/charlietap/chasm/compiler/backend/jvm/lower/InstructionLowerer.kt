package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.cir.Instruction
import io.github.charlietap.chasm.cir.MemoryInstruction
import io.github.charlietap.chasm.cir.NumericInstruction
import io.github.charlietap.chasm.cir.ParametricInstruction
import io.github.charlietap.chasm.cir.ReferenceInstruction
import io.github.charlietap.chasm.cir.TableInstruction
import io.github.charlietap.chasm.cir.VariableInstruction
import io.github.charlietap.chasm.compiler.backend.abi.UNREACHABLE
import io.github.charlietap.klaas.CodeMark

internal fun lowerInstruction(
    instruction: Instruction,
    context: LowerContext,
) {
    when (instruction) {
        is NumericInstruction -> lowerNumericInstruction(context)
        is VariableInstruction -> lowerVariableInstruction(instruction, context)
        is ParametricInstruction -> lowerParametricInstruction(instruction, context)
        is ControlInstruction -> lowerControlInstruction(instruction, context)
        is AdminInstruction -> lowerAdminInstruction(instruction, context)
        is MemoryInstruction -> lowerMemoryInstruction(instruction, context)
        is TableInstruction -> lowerTableInstruction(instruction, context)
        is ReferenceInstruction -> lowerReferenceInstruction(instruction, context)
        is AggregateInstruction -> lowerAggregateInstruction(context)
    }
}

internal fun LowerContext.lowerFunctionBody(
    frameCost: Int,
): CodeMark {

    val scratchMark = lowerPrologue(frameCost)
    lowerPositions(function.instructions.indices)
    positionSizes?.set(function.instructions.size, emittedSize)

    val needsEndTrap = emit.fallsThrough() || function.exceptions != null || hasLabel(function.instructions.size)
    if (needsEndTrap) {
        emit.place(bodyEnd)
        trapUnreachable()
    } else {
        emit.placeWithoutFrame(bodyEnd)
    }

    lowerExceptionHandling()
    lowerOutOfLine()

    return scratchMark
}

internal fun LowerContext.lowerPositions(positions: IntRange) {
    for (position in positions) {

        enterInstruction(position)
        positionSizes?.set(position, emittedSize)

        val leader = slotKindFlow.leader(position)
        val labelled = hasLabel(position)
        val needsFrame = position == positions.first || leader || labelled || !emit.fallsThrough()
        if (needsFrame || module.options.stacktraces) {
            val label = placement(position, labelled)
            if (needsFrame) {
                emit.place(label)
            } else {
                emit.placeWithoutFrame(label)
            }
            markSite(position)
        }

        if (slotKindFlow.reached(position)) {
            lowerInstruction(function.instructions[position], this)
        } else if (leader || position == positions.first) {
            trapUnreachable()
        }
    }
}

internal fun LowerContext.lowerOutOfLine() {
    outOfLine.forEach { path -> path() }
}

private fun LowerContext.trapUnreachable() = trap(UNREACHABLE)
