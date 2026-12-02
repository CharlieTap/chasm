package io.github.charlietap.chasm.compiler.backend.dex.analysis

import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.cir.MemoryInstruction
import io.github.charlietap.chasm.cir.TableInstruction
import io.github.charlietap.chasm.compiler.backend.abi.CALL_INDIRECT_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.CALL_REFERENCE_OBJECTS
import io.github.charlietap.chasm.compiler.backend.abi.REQUEST_TAIL_INDIRECT_OBJECTS
import io.github.charlietap.chasm.compiler.backend.dex.DexWorkerState
import io.github.charlietap.chasm.compiler.backend.function.CallKind
import io.github.charlietap.chasm.compiler.backend.function.FunctionPlan

private const val TAIL_CALL_INDIRECT_WORDS = 6

private const val FIELD_SET_WORDS = 6

private const val ARRAY_NEW_FIXED_WORDS = 4

private const val ARRAY_COPY_WORDS = 8

internal class CallWindow(
    val windowWords: Int,
    val temporaries: Int,
)

internal fun analyzeCallWindow(
    worker: DexWorkerState,
    plan: FunctionPlan,
): CallWindow {
    val forms = plan.table.forms
    val accesses = plan.table.accesses
    val calls = plan.calls
    val instructions = forms.function.instructions
    var helperWords = 0
    var directWords = 0
    var temporaries = 0
    for (position in instructions.indices) {
        when (val instruction = instructions[position]) {
            is ControlInstruction -> {
                val call = forms.callSite(position)
                if (call != null) {
                    val kind = calls.kind(position)
                    if (kind == CallKind.Direct || kind == CallKind.TypedIndirect || kind == CallKind.TypedReference) {
                        directWords = maxOf(directWords, worker.functionSignature(call.typeIndex).argumentWords)
                    }
                    if (calls.bridges(position)) {
                        helperWords = maxOf(helperWords, CALL_INDIRECT_OBJECTS.words)
                    }
                }
                when (instruction) {
                    is ControlInstruction.CallIndirectI, is ControlInstruction.CallIndirectS -> {
                        helperWords = maxOf(helperWords, CALL_INDIRECT_OBJECTS.words)
                    }
                    is ControlInstruction.ReturnCallIndirectI, is ControlInstruction.ReturnCallIndirectS -> {
                        helperWords = maxOf(helperWords, TAIL_CALL_INDIRECT_WORDS, REQUEST_TAIL_INDIRECT_OBJECTS.words + 1)
                    }
                    is ControlInstruction.CallRefS -> {
                        helperWords = maxOf(helperWords, CALL_REFERENCE_OBJECTS.words)
                    }
                    is ControlInstruction.ReturnCall -> {
                        temporaries = maxOf(temporaries, instruction.operands.wasm.size)
                    }
                    else -> Unit
                }
            }
            is AdminInstruction -> when (instruction) {
                is AdminInstruction.CopySlots -> {
                    temporaries = maxOf(temporaries, instruction.sourceSlots.size)
                }
                is AdminInstruction.JumpCopies -> {
                    temporaries = maxOf(temporaries, instruction.operands.size)
                }
                else -> Unit
            }
            is MemoryInstruction -> {
                if (accesses.accessIndexAt(position) < 0) {
                    helperWords = maxOf(helperWords, forms.helperCall(position)?.words ?: 0)
                }
            }
            is AggregateInstruction -> {
                val words = when (instruction) {
                    is AggregateInstruction.StructSetI, is AggregateInstruction.StructSetS -> FIELD_SET_WORDS
                    is AggregateInstruction.ArraySetIi, is AggregateInstruction.ArraySetIs,
                    is AggregateInstruction.ArraySetSi, is AggregateInstruction.ArraySetSs,
                    -> FIELD_SET_WORDS
                    is AggregateInstruction.ArrayNewFixedS -> ARRAY_NEW_FIXED_WORDS
                    else -> if (instruction.isArrayCopy()) ARRAY_COPY_WORDS else forms.helperCall(position)?.words ?: 0
                }
                helperWords = maxOf(helperWords, words)
            }
            is TableInstruction -> {
                helperWords = maxOf(helperWords, forms.helperCall(position)?.words ?: 0)
            }
            else -> Unit
        }
    }
    val windowWords = maxOf(3 + directWords, if (helperWords > 0) 1 + helperWords else 0)
    return CallWindow(windowWords, temporaries)
}
