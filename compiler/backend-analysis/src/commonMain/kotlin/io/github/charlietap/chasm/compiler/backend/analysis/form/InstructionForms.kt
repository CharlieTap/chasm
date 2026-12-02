package io.github.charlietap.chasm.compiler.backend.analysis.form

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.cir.Instruction
import io.github.charlietap.chasm.cir.MemoryInstruction
import io.github.charlietap.chasm.cir.NumericInstruction
import io.github.charlietap.chasm.cir.TableInstruction
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces

@InternalChasmApi
class InstructionForms(
    val function: CirFunction,
    val declarations: ModuleIndexSpaces,
    private val storage: InstructionFormStorage = InstructionFormStorage(),
) {
    private val instructions = function.instructions
    private val decoded = storage.decoded(instructions.size)
    private var numericForms: Array<NumericForm?>? = null
    private var memoryAccesses: Array<MemoryAccess?>? = null
    private var helperCalls: Array<HelperCall?>? = null
    private var callSites: Array<CallSite?>? = null
    private var bulkOperations: Array<BulkMemory?>? = null
    private var tailCalls: Array<List<Operand>?>? = null

    val size: Int get() = instructions.size

    fun instruction(position: Int): Instruction {
        return instructions[position]
    }

    fun numeric(position: Int): NumericForm {
        val forms = numericForms ?: storage.numericForms(size).also { created -> numericForms = created }
        if (isFirstRequest(position, NUMERIC)) {
            forms[position] = (instructions[position] as NumericInstruction).form()
        }
        return checkNotNull(forms[position])
    }

    fun access(position: Int): MemoryAccess? {
        val instruction = instructions[position] as? MemoryInstruction ?: return null
        val accesses = memoryAccesses ?: storage.memoryAccesses(size).also { created -> memoryAccesses = created }
        if (isFirstRequest(position, ACCESS)) {
            accesses[position] = instruction.access()
        }
        return accesses[position]
    }

    fun helperCall(position: Int): HelperCall? {
        val instruction = instructions[position]
        if (instruction !is MemoryInstruction && instruction !is TableInstruction && instruction !is AggregateInstruction) {
            return null
        }
        val calls = helperCalls ?: storage.helperCalls(size).also { created -> helperCalls = created }
        if (isFirstRequest(position, HELPER)) {
            calls[position] = instruction.helperCall()
        }
        return calls[position]
    }

    fun callSite(position: Int): CallSite? {
        val instruction = instructions[position] as? ControlInstruction ?: return null
        val sites = callSites ?: storage.callSites(size).also { created -> callSites = created }
        if (isFirstRequest(position, CALL)) {
            sites[position] = instruction.callSite(declarations)
        }
        return sites[position]
    }

    fun bulk(position: Int): BulkMemory? {
        val instruction = instructions[position] as? MemoryInstruction ?: return null
        val operations = bulkOperations ?: storage.bulkOperations(size).also { created -> bulkOperations = created }
        if (isFirstRequest(position, BULK)) {
            operations[position] = instruction.bulk()
        }
        return operations[position]
    }

    fun tailCallArguments(position: Int): List<Operand>? {
        val instruction = instructions[position] as? ControlInstruction ?: return null
        val arguments = tailCalls ?: storage.tailCalls(size).also { created -> tailCalls = created }
        if (isFirstRequest(position, TAIL_CALL)) {
            arguments[position] = instruction.tailCallArguments()
        }
        return arguments[position]
    }

    fun prepareForSharing() {
        for (position in 0 until size) {
            if (instructions[position] is NumericInstruction) {
                numeric(position)
            }
            access(position)
            helperCall(position)
            callSite(position)
            bulk(position)
            tailCallArguments(position)
        }
    }

    private fun isFirstRequest(
        position: Int,
        form: Int,
    ): Boolean {
        val flags = decoded[position].toInt()
        if (flags and form != 0) {
            return false
        }
        decoded[position] = (flags or form).toByte()
        return true
    }
}

@InternalChasmApi
class InstructionFormStorage {
    private var decoded = ByteArray(0)
    private var numericForms = arrayOfNulls<NumericForm>(0)
    private var memoryAccesses = arrayOfNulls<MemoryAccess>(0)
    private var helperCalls = arrayOfNulls<HelperCall>(0)
    private var callSites = arrayOfNulls<CallSite>(0)
    private var bulkOperations = arrayOfNulls<BulkMemory>(0)
    private var tailCalls = arrayOfNulls<List<Operand>>(0)
    private var numericUsed = 0
    private var accessUsed = 0
    private var helperUsed = 0
    private var callUsed = 0
    private var bulkUsed = 0
    private var tailCallUsed = 0

    internal fun decoded(size: Int): ByteArray {
        if (!fitsCapacity(decoded.size, size)) decoded = ByteArray(size)
        decoded.fill(0, 0, size)
        numericForms.fill(null, 0, numericUsed)
        memoryAccesses.fill(null, 0, accessUsed)
        helperCalls.fill(null, 0, helperUsed)
        callSites.fill(null, 0, callUsed)
        bulkOperations.fill(null, 0, bulkUsed)
        tailCalls.fill(null, 0, tailCallUsed)
        numericUsed = 0
        accessUsed = 0
        helperUsed = 0
        callUsed = 0
        bulkUsed = 0
        tailCallUsed = 0
        return decoded
    }

    internal fun numericForms(size: Int): Array<NumericForm?> {
        if (!fitsCapacity(numericForms.size, size)) numericForms = arrayOfNulls(size)
        numericUsed = size
        return numericForms
    }

    internal fun memoryAccesses(size: Int): Array<MemoryAccess?> {
        if (!fitsCapacity(memoryAccesses.size, size)) memoryAccesses = arrayOfNulls(size)
        accessUsed = size
        return memoryAccesses
    }

    internal fun helperCalls(size: Int): Array<HelperCall?> {
        if (!fitsCapacity(helperCalls.size, size)) helperCalls = arrayOfNulls(size)
        helperUsed = size
        return helperCalls
    }

    internal fun callSites(size: Int): Array<CallSite?> {
        if (!fitsCapacity(callSites.size, size)) callSites = arrayOfNulls(size)
        callUsed = size
        return callSites
    }

    internal fun bulkOperations(size: Int): Array<BulkMemory?> {
        if (!fitsCapacity(bulkOperations.size, size)) bulkOperations = arrayOfNulls(size)
        bulkUsed = size
        return bulkOperations
    }

    internal fun tailCalls(size: Int): Array<List<Operand>?> {
        if (!fitsCapacity(tailCalls.size, size)) tailCalls = arrayOfNulls(size)
        tailCallUsed = size
        return tailCalls
    }

    private fun fitsCapacity(
        capacity: Int,
        size: Int,
    ): Boolean {
        return capacity >= size && capacity <= maxOf(size * RETAINED_GROWTH, RETAINED_CAPACITY)
    }

    private companion object {
        const val RETAINED_GROWTH = 4
        const val RETAINED_CAPACITY = 16_384
    }
}

private const val NUMERIC = 1

private const val ACCESS = 2

private const val HELPER = 4

private const val CALL = 8

private const val BULK = 16

private const val TAIL_CALL = 32
