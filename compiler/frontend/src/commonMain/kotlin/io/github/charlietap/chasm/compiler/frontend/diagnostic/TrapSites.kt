package io.github.charlietap.chasm.compiler.frontend.diagnostic

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.instruction.AggregateInstruction
import io.github.charlietap.chasm.ast.instruction.ControlInstruction
import io.github.charlietap.chasm.ast.instruction.Instruction
import io.github.charlietap.chasm.ast.instruction.MemoryInstruction
import io.github.charlietap.chasm.ast.instruction.NumericInstruction
import io.github.charlietap.chasm.ast.instruction.ReferenceInstruction
import io.github.charlietap.chasm.ast.instruction.TableInstruction

@InternalChasmApi
class TrapSourceLocator {

    fun sourceIndex(
        body: List<Instruction>,
        start: Int,
        end: Int,
        fusedPart: Int = 0,
    ): Int {

        if (start < 0 || start >= body.size || end <= start) {
            return NO_SOURCE_INDEX
        }

        val limit = minOf(end, body.size)
        if (limit - start == 1) {
            return start
        }

        var lastTrapping = NO_SOURCE_INDEX
        var trappingBefore = 0
        for (index in start until limit) {
            if (body[index].canTrap()) {
                if (trappingBefore == fusedPart) {
                    return index
                }
                lastTrapping = index
                trappingBefore++
            }
        }

        return if (lastTrapping == NO_SOURCE_INDEX) start else lastTrapping
    }
}

/**
 * The memory [instruction] accesses when it is a memory instruction, packed
 * as `(first + 1) or ((second + 1) shl 16)`, where first is the memory, or a
 * copy's source, and second is a copy's destination; zero otherwise.
 */
@InternalChasmApi
fun trapSiteMemories(
    instruction: Instruction?,
): Int = when (instruction) {
    is MemoryInstruction.Load -> packMemories(instruction.memoryIndex.idx.toInt())
    is MemoryInstruction.Store -> packMemories(instruction.memoryIndex.idx.toInt())
    is MemoryInstruction.MemoryFill -> packMemories(instruction.memoryIndex.idx.toInt())
    is MemoryInstruction.MemoryInit -> packMemories(instruction.memoryIndex.idx.toInt())
    is MemoryInstruction.MemoryCopy -> packMemories(instruction.srcIndex.idx.toInt(), instruction.dstIndex.idx.toInt())
    else -> 0
}

// Indices too large to pack are left unknown, so the access is matched by its memory instead.
private fun packMemories(
    first: Int,
    second: Int = -1,
): Int = if (first + 1 > MAX_PACKED || second + 1 > MAX_PACKED) 0 else (first + 1) or ((second + 1) shl 16)

private const val MAX_PACKED = 0x7FFF

@InternalChasmApi
const val NO_SOURCE_INDEX = -1

private fun Instruction.canTrap(): Boolean = when (this) {
    is NumericInstruction -> when (this) {
        NumericInstruction.I32DivS,
        NumericInstruction.I32DivU,
        NumericInstruction.I32RemS,
        NumericInstruction.I32RemU,
        NumericInstruction.I64DivS,
        NumericInstruction.I64DivU,
        NumericInstruction.I64RemS,
        NumericInstruction.I64RemU,
        NumericInstruction.I32TruncF32S,
        NumericInstruction.I32TruncF32U,
        NumericInstruction.I32TruncF64S,
        NumericInstruction.I32TruncF64U,
        NumericInstruction.I64TruncF32S,
        NumericInstruction.I64TruncF32U,
        NumericInstruction.I64TruncF64S,
        NumericInstruction.I64TruncF64U,
        -> true
        else -> false
    }

    is MemoryInstruction -> when (this) {
        is MemoryInstruction.Load,
        is MemoryInstruction.Store,
        is MemoryInstruction.MemoryCopy,
        is MemoryInstruction.MemoryFill,
        is MemoryInstruction.MemoryInit,
        -> true
        else -> false
    }

    is ControlInstruction -> when (this) {
        ControlInstruction.Unreachable,
        is ControlInstruction.Call,
        is ControlInstruction.CallIndirect,
        is ControlInstruction.CallRef,
        is ControlInstruction.ReturnCall,
        is ControlInstruction.ReturnCallIndirect,
        is ControlInstruction.ReturnCallRef,
        is ControlInstruction.Throw,
        ControlInstruction.ThrowRef,
        -> true
        else -> false
    }

    is TableInstruction -> when (this) {
        is TableInstruction.TableGet,
        is TableInstruction.TableSet,
        is TableInstruction.TableCopy,
        is TableInstruction.TableFill,
        is TableInstruction.TableInit,
        -> true
        else -> false
    }

    is ReferenceInstruction -> when (this) {
        ReferenceInstruction.RefAsNonNull,
        is ReferenceInstruction.RefCast,
        -> true
        else -> false
    }

    is AggregateInstruction -> true

    else -> false
}
