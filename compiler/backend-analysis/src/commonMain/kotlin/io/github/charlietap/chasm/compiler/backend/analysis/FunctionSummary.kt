package io.github.charlietap.chasm.compiler.backend.analysis

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.AdminInstruction
import io.github.charlietap.chasm.cir.AggregateInstruction
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.ControlInstruction
import io.github.charlietap.chasm.cir.GlobalIndex
import io.github.charlietap.chasm.cir.Instruction
import io.github.charlietap.chasm.cir.MemoryInstruction
import io.github.charlietap.chasm.cir.NumericInstruction
import io.github.charlietap.chasm.cir.ParametricInstruction
import io.github.charlietap.chasm.cir.ReferenceInstruction
import io.github.charlietap.chasm.cir.ReferenceType
import io.github.charlietap.chasm.cir.TableInstruction
import io.github.charlietap.chasm.cir.VariableInstruction
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.analysis.form.NO_ACCESSED_MEMORY
import io.github.charlietap.chasm.compiler.backend.analysis.form.accessedMemory
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTest
import io.github.charlietap.chasm.compiler.backend.analysis.gc.ReferenceTests
import io.github.charlietap.chasm.type.ValueType
import kotlin.jvm.JvmInline

@InternalChasmApi
@JvmInline
value class FunctionEffects(val bits: Int) {

    val requestsTailCall: Boolean get() = bits and TAIL != 0

    val usesExceptions: Boolean get() = bits and EXCEPTIONS != 0

    val mayGrowMemory: Boolean get() = bits and GROWS != 0

    val mayUnwind: Boolean get() = bits and UNWINDS != 0

    val catchesExceptionReference: Boolean get() = bits and CATCHES_REFERENCE != 0

    companion object {
        const val TAIL = 1
        const val EXCEPTIONS = 2
        const val GROWS = 4
        const val UNWINDS = 8
        const val CATCHES_REFERENCE = 16
    }
}

@InternalChasmApi
@JvmInline
value class ResourceKey(val bits: Int) {

    fun resource(): Resource {

        val index = bits and INDEX_MASK

        return when (bits ushr KIND_SHIFT) {
            GLOBAL -> Resource.Global(index)
            REFERENCE_GLOBAL -> Resource.ReferenceGlobal(index)
            REFERENCE_TABLE -> Resource.ReferenceTable(index)
            MEMORY -> Resource.Memory(index)
            RTT -> Resource.Rtt(index)
            else -> error("resource key $bits has no resource kind")
        }
    }

    companion object {

        internal const val KIND_SHIFT = 28
        internal const val INDEX_MASK = (1 shl KIND_SHIFT) - 1
        internal const val GLOBAL = 1
        internal const val REFERENCE_GLOBAL = 2
        internal const val REFERENCE_TABLE = 3
        internal const val MEMORY = 4
        internal const val RTT = 5

        internal fun of(
            kind: Int,
            index: Int,
        ): ResourceKey {
            return ResourceKey((kind shl KIND_SHIFT) or index)
        }
    }
}

@InternalChasmApi
fun Resource.key(): ResourceKey {
    return when (this) {
        is Resource.Global -> ResourceKey.of(ResourceKey.GLOBAL, index)
        is Resource.ReferenceGlobal -> ResourceKey.of(ResourceKey.REFERENCE_GLOBAL, index)
        is Resource.ReferenceTable -> ResourceKey.of(ResourceKey.REFERENCE_TABLE, index)
        is Resource.Memory -> ResourceKey.of(ResourceKey.MEMORY, index)
        is Resource.Rtt -> ResourceKey.of(ResourceKey.RTT, typeIndex)
        else -> error("$this has no resource key")
    }
}

@InternalChasmApi
class ResourceCensus(
    val keys: IntArray,
    val counts: IntArray,
) {

    fun key(index: Int): ResourceKey {
        return ResourceKey(keys[index])
    }
}

@InternalChasmApi
class FunctionSummary(
    val effects: FunctionEffects,
    val callees: IntArray,
    val indirectTypes: IntArray,
    val bridged: IntArray,
    val referenced: IntArray,
    val resources: ResourceCensus,
)

@InternalChasmApi
class FunctionSummarizer(
    private val spaces: ModuleIndexSpaces,
    private val referenceTests: ReferenceTests,
) {

    private val callees = DistinctInts()

    private val census = CensusCollector()

    fun summarize(function: CirFunction): FunctionSummary {

        val instructions = function.instructions
        val regions = function.exceptions?.regions?.takeIf { regions -> regions.isNotEmpty() }?.let { regions ->
            innermostRegions(regions, instructions.size)
        }
        var effects = if (function.exceptions != null) FunctionEffects.EXCEPTIONS else 0
        val indirectTypes = IntCollector()
        val bridged = IntCollector()
        val referenced = IntCollector()
        callees.clear()
        census.clear()

        for (position in instructions.indices) {
            val instruction = instructions[position]
            census.count(instruction)
            when (instruction) {
                is ControlInstruction -> when (instruction) {
                    is ControlInstruction.Call -> {
                        callees.add(instruction.function.index)
                        if (spaces.isImported(instruction.function)) {
                            bridged.add(instruction.function.index)
                        }
                    }
                    is ControlInstruction.ReturnCall -> {
                        effects = effects or FunctionEffects.TAIL
                        callees.add(instruction.function.index)
                        val region = regions?.get(position) ?: -1
                        if (!instruction.isSelfTailCall(function, region)) {
                            bridged.add(instruction.function.index)
                        }
                    }
                    is ControlInstruction.CallIndirectI -> {
                        effects = effects or FunctionEffects.GROWS or FunctionEffects.UNWINDS
                        indirectTypes.add(instruction.type.index)
                    }
                    is ControlInstruction.CallIndirectS -> {
                        effects = effects or FunctionEffects.GROWS or FunctionEffects.UNWINDS
                        indirectTypes.add(instruction.type.index)
                    }
                    is ControlInstruction.CallRefS -> {
                        effects = effects or FunctionEffects.GROWS or FunctionEffects.UNWINDS
                        indirectTypes.add(instruction.type.index)
                    }
                    is ControlInstruction.ReturnCallIndirectI -> {
                        effects = effects or FunctionEffects.TAIL or FunctionEffects.GROWS or FunctionEffects.UNWINDS
                    }
                    is ControlInstruction.ReturnCallIndirectS -> {
                        effects = effects or FunctionEffects.TAIL or FunctionEffects.GROWS or FunctionEffects.UNWINDS
                    }
                    is ControlInstruction.ReturnCallRefS -> {
                        effects = effects or FunctionEffects.TAIL or FunctionEffects.GROWS or FunctionEffects.UNWINDS
                    }
                    is ControlInstruction.Throw, is ControlInstruction.ThrowRefS -> {
                        effects = effects or FunctionEffects.EXCEPTIONS or FunctionEffects.UNWINDS
                    }
                    else -> Unit
                }
                is MemoryInstruction -> {
                    if (instruction is MemoryInstruction.MemoryGrowI || instruction is MemoryInstruction.MemoryGrowS) {
                        effects = effects or FunctionEffects.GROWS
                    }
                }
                is ReferenceInstruction.RefFuncS -> referenced.add(instruction.function.index)
                else -> Unit
            }
        }

        val catchesReference = function.exceptions?.regions.orEmpty().any { region -> region.catches.any { handler -> handler.exceptionReference } }
        if (catchesReference) {
            effects = effects or FunctionEffects.CATCHES_REFERENCE
        }

        return FunctionSummary(
            effects = FunctionEffects(effects),
            callees = callees.toArray(),
            indirectTypes = indirectTypes.toArray(),
            bridged = bridged.toArray(),
            referenced = referenced.toArray(),
            resources = census.toCensus(),
        )
    }

    fun resources(
        function: CirFunction,
        start: Int,
        end: Int,
    ): ResourceCensus {

        census.clear()
        for (position in start until end) {
            census.count(function.instructions[position])
        }

        return census.toCensus()
    }

    private fun CensusCollector.count(instruction: Instruction) {
        when (instruction) {
            is NumericInstruction, is ParametricInstruction, is TableInstruction -> Unit
            is MemoryInstruction -> {
                val memory = instruction.accessedMemory()
                if (memory != NO_ACCESSED_MEMORY) {
                    add(ResourceKey.MEMORY, memory)
                }
            }
            is ControlInstruction -> when (instruction) {
                is ControlInstruction.CallIndirectI -> add(ResourceKey.REFERENCE_TABLE, instruction.table.index)
                is ControlInstruction.CallIndirectS -> add(ResourceKey.REFERENCE_TABLE, instruction.table.index)
                is ControlInstruction.ReturnCallIndirectI -> add(ResourceKey.REFERENCE_TABLE, instruction.table.index)
                is ControlInstruction.ReturnCallIndirectS -> add(ResourceKey.REFERENCE_TABLE, instruction.table.index)
                else -> Unit
            }
            is VariableInstruction -> when (instruction) {
                is VariableInstruction.GlobalGetS -> addGlobal(instruction.global)
                is VariableInstruction.GlobalSetI -> addGlobal(instruction.global)
                is VariableInstruction.GlobalSetS -> addGlobal(instruction.global)
            }
            is AdminInstruction -> when (instruction) {
                is AdminInstruction.JumpOnCastI -> addTest(instruction.typeTest)
                is AdminInstruction.JumpOnCastS -> addTest(instruction.typeTest)
                is AdminInstruction.JumpOnCastFailI -> addTest(instruction.typeTest)
                is AdminInstruction.JumpOnCastFailS -> addTest(instruction.typeTest)
                else -> Unit
            }
            is ReferenceInstruction -> when (instruction) {
                is ReferenceInstruction.RefCastS -> addTest(instruction.typeTest)
                is ReferenceInstruction.RefTestS -> addTest(instruction.typeTest)
                else -> Unit
            }
            is AggregateInstruction -> countAggregate(instruction)
        }
    }

    private fun CensusCollector.countAggregate(instruction: AggregateInstruction) {
        when (instruction) {
            is AggregateInstruction.RefCastStructGetS -> addTest(instruction.typeTest)
            is AggregateInstruction.StructNewS -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.StructNewDefaultS -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewIi -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewIs -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewSi -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewSs -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewDefaultI -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewDefaultS -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewFixedS -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewDataIi -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewDataIs -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewDataSi -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewDataSs -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewElementIi -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewElementIs -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewElementSi -> add(ResourceKey.RTT, instruction.type.index)
            is AggregateInstruction.ArrayNewElementSs -> add(ResourceKey.RTT, instruction.type.index)
            else -> Unit
        }
    }

    private fun CensusCollector.addGlobal(global: GlobalIndex) {
        if (spaces.globalType(global) is ValueType.Reference) {
            add(ResourceKey.REFERENCE_GLOBAL, global.index)
        } else {
            add(ResourceKey.GLOBAL, global.index)
        }
    }

    private fun CensusCollector.addTest(type: ReferenceType) {

        val test = referenceTests.test(type.heapType)
        if (test is ReferenceTest.Defined) {
            add(ResourceKey.RTT, test.typeIndex)
        }
    }
}

private class CensusCollector {

    private val keys = DistinctInts()
    private val counts = IntCollector()

    fun add(
        kind: Int,
        index: Int,
    ) {

        val position = keys.indexOf(ResourceKey.of(kind, index).bits)
        if (position == counts.size) {
            counts.add(1)
        } else {
            counts.increment(position)
        }
    }

    fun clear() {
        keys.clear()
        counts.clear()
    }

    fun toCensus(): ResourceCensus {
        return ResourceCensus(keys.toArray(), counts.toArray())
    }
}

private class DistinctInts {

    private var buckets = IntArray(INITIAL_CAPACITY) { EMPTY_BUCKET }
    private val values = IntCollector()

    fun add(value: Int) {
        indexOf(value)
    }

    fun indexOf(value: Int): Int {

        if ((values.size + 1) * LOAD_DENOMINATOR > buckets.size * LOAD_NUMERATOR) {
            grow()
        }

        val bucket = bucketOf(buckets, value)
        val index = buckets[bucket]
        if (index != EMPTY_BUCKET) {
            return index
        }

        buckets[bucket] = values.size
        values.add(value)

        return values.size - 1
    }

    fun clear() {

        if (buckets.size > RETAINED_CAPACITY) {
            buckets = IntArray(INITIAL_CAPACITY) { EMPTY_BUCKET }
        } else {
            for (index in values.size - 1 downTo 0) {
                buckets[bucketOf(buckets, values[index])] = EMPTY_BUCKET
            }
        }
        values.clear()
    }

    fun toArray(): IntArray {
        return values.toArray()
    }

    private fun grow() {

        val grown = IntArray(buckets.size * 2) { EMPTY_BUCKET }
        for (index in 0 until values.size) {
            grown[bucketOf(grown, values[index])] = index
        }
        buckets = grown
    }

    private fun bucketOf(
        table: IntArray,
        value: Int,
    ): Int {

        val mask = table.size - 1
        var bucket = (value * HASH_MULTIPLIER) and mask
        while (table[bucket] != EMPTY_BUCKET && values[table[bucket]] != value) {
            bucket = (bucket + 1) and mask
        }

        return bucket
    }

    private companion object {
        const val INITIAL_CAPACITY = 16
        const val RETAINED_CAPACITY = 4_096
        const val EMPTY_BUCKET = -1
        const val HASH_MULTIPLIER = -0x61c88647
        const val LOAD_NUMERATOR = 1
        const val LOAD_DENOMINATOR = 2
    }
}

private class IntCollector {

    private var values = EMPTY
    var size = 0
        private set

    operator fun get(index: Int): Int {
        return values[index]
    }

    fun add(value: Int) {
        if (size == values.size) {
            values = values.copyOf(maxOf(INITIAL_CAPACITY, size * 2))
        }
        values[size++] = value
    }

    fun increment(index: Int) {
        values[index]++
    }

    fun clear() {
        size = 0
    }

    fun toArray(): IntArray {
        return if (size == 0) EMPTY else values.copyOf(size)
    }

    private companion object {
        val EMPTY = IntArray(0)
        const val INITIAL_CAPACITY = 4
    }
}
