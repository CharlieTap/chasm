package io.github.charlietap.chasm.benchmark.type

import io.github.charlietap.chasm.benchmark.BenchmarkConfig
import io.github.charlietap.chasm.benchmark.StabilizedBenchmark
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.RTT
import io.github.charlietap.chasm.type.table.StoreTypes
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Blackhole
import kotlinx.benchmark.Measurement
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Param
import kotlinx.benchmark.Scope
import kotlinx.benchmark.Setup
import kotlinx.benchmark.State
import kotlinx.benchmark.Warmup

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.NANOSECONDS)
@Warmup(iterations = BenchmarkConfig.WARMUP_ITERATIONS, time = BenchmarkConfig.ITERATION_TIME)
@Measurement(iterations = BenchmarkConfig.MEASUREMENT_ITERATIONS, time = BenchmarkConfig.ITERATION_TIME)
class RuntimeTypeBenchmark : StabilizedBenchmark() {

    @Param("1", "8", "64")
    var chainDepth: Int = 0

    private lateinit var types: ModuleTypes
    private lateinit var equivalentTypes: ModuleTypes
    private lateinit var store: StoreTypes
    private var root = RTT(-1)
    private var leaf = RTT(-1)
    private var unrelated = RTT(-1)

    @Setup
    fun setup() {
        types = typeChain(chainDepth)
        equivalentTypes = typeChain(chainDepth)
        store = StoreTypes()

        val instance = checkNotNull(store.allocate(types))
        root = instance.rtt(0)
        leaf = instance.rtt(instance.count - 1)
        unrelated = checkNotNull(store.allocate(typeChain(1, parameterCount = 1))).rtt(0)
    }

    @Benchmark
    fun rootSubTypeCheck(blackhole: Blackhole) {
        blackhole.consume(store.isSubType(leaf, root))
    }

    @Benchmark
    fun unrelatedSubTypeCheck(blackhole: Blackhole) {
        blackhole.consume(store.isSubType(leaf, unrelated))
    }

    @Benchmark
    fun equivalentModuleTypeAllocation(blackhole: Blackhole) {
        blackhole.consume(store.allocate(equivalentTypes))
    }

    @Benchmark
    fun coldModuleTypeAllocation(blackhole: Blackhole) {
        blackhole.consume(StoreTypes().allocate(types))
    }

    private fun typeChain(
        depth: Int,
        parameterCount: Int = 0,
    ): ModuleTypes {

        val canonicalizer = TypeCanonicalizer()
        val ids = IntArray(depth)

        repeat(depth) { index ->
            ids[index] = canonicalizer.recursiveType(1) {
                subType(
                    kind = CompositeKind.Function,
                    final = false,
                    superType = if (index == 0) Types.NO_SUPER_TYPE else ids[index - 1],
                ) {
                    parameterCount(parameterCount)
                    repeat(parameterCount) { type(TypeWord.I32) }
                }
            }
        }

        return ModuleTypes(canonicalizer.types, ids, invalid = null)
    }
}
