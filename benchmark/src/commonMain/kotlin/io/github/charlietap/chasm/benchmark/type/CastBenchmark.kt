package io.github.charlietap.chasm.benchmark.type

import com.goncalossilva.resources.Resource
import io.github.charlietap.chasm.benchmark.BenchmarkConfig
import io.github.charlietap.chasm.benchmark.StabilizedBenchmark
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.embedding.value.NumberValue
import kotlinx.benchmark.Benchmark
import kotlinx.benchmark.BenchmarkMode
import kotlinx.benchmark.BenchmarkTimeUnit
import kotlinx.benchmark.Blackhole
import kotlinx.benchmark.Measurement
import kotlinx.benchmark.Mode
import kotlinx.benchmark.OutputTimeUnit
import kotlinx.benchmark.Scope
import kotlinx.benchmark.State
import kotlinx.benchmark.Warmup
import kotlinx.coroutines.runBlocking

@State(Scope.Benchmark)
@BenchmarkMode(Mode.AverageTime)
@OutputTimeUnit(BenchmarkTimeUnit.MICROSECONDS)
@Warmup(iterations = BenchmarkConfig.WARMUP_ITERATIONS, time = BenchmarkConfig.ITERATION_TIME)
@Measurement(iterations = BenchmarkConfig.MEASUREMENT_ITERATIONS, time = BenchmarkConfig.ITERATION_TIME)
class CastBenchmark : StabilizedBenchmark() {

    private val store = store()
    private val instance = runBlocking {
        val module = module(Resource("benchmark/casts.wasm").readBytes()).expect("Failed to decode cast benchmark module")
        instance(store, module, emptyList())
    }.expect("Failed to instantiate cast benchmark module")
    private val arguments = listOf(NumberValue.I32(CAST_COUNT))

    private val testConcreteHit = function(instance, "testConcreteHit")
    private val testConcreteMiss = function(instance, "testConcreteMiss")
    private val testAbstractHit = function(instance, "testAbstractHit")
    private val testAbstractMiss = function(instance, "testAbstractMiss")
    private val castConcrete = function(instance, "castConcrete")
    private val castAbstract = function(instance, "castAbstract")
    private val callIndirect = function(instance, "callIndirect")

    @Benchmark
    fun testConcreteHit(blackhole: Blackhole) {
        blackhole.consume(testConcreteHit(arguments))
    }

    @Benchmark
    fun testConcreteMiss(blackhole: Blackhole) {
        blackhole.consume(testConcreteMiss(arguments))
    }

    @Benchmark
    fun testAbstractHit(blackhole: Blackhole) {
        blackhole.consume(testAbstractHit(arguments))
    }

    @Benchmark
    fun testAbstractMiss(blackhole: Blackhole) {
        blackhole.consume(testAbstractMiss(arguments))
    }

    @Benchmark
    fun castConcrete(blackhole: Blackhole) {
        blackhole.consume(castConcrete(arguments))
    }

    @Benchmark
    fun castAbstract(blackhole: Blackhole) {
        blackhole.consume(castAbstract(arguments))
    }

    @Benchmark
    fun callIndirect(blackhole: Blackhole) {
        blackhole.consume(callIndirect(arguments))
    }

    private companion object {
        const val CAST_COUNT = 10_000
    }
}
