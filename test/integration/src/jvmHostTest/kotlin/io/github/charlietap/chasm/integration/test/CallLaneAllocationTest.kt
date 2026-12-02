package io.github.charlietap.chasm.integration.test

import com.goncalossilva.resources.Resource
import com.sun.management.ThreadMXBean
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.integration.ClassFiles
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ResultType
import io.github.charlietap.chasm.type.ValueType
import kotlinx.coroutines.test.runTest
import java.lang.management.ManagementFactory
import kotlin.test.Test
import kotlin.test.assertTrue

class CallLaneAllocationTest {

    @Test
    fun `the allocation of a guest loop calling an import does not grow with its iterations`() = runTest {

        val engine = ClassFiles()
        val config = RuntimeConfig()
        val module = engine.module(Resource("integration/$FIXTURE.wasm").readBytes(), config)
        val store = engine.store(module, config)
        val unary = FunctionType(ResultType(listOf(I32)), ResultType(emptyList()))
        val ignore = HostFunction { _, _ -> }
        val imports = IMPORTS.map { (name, type) -> Import("env", name, function(store, type ?: unary, ignore)) }
        val loaded = instance(store, module, imports).expect("instantiates")
        val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean

        repeat(WARM_UP_ROUNDS) { invoke(loaded, "record_loop", listOf(NumberValue.I32(SHORT_LOOP))).expect("warm up") }
        val beforeShort = threads.currentThreadAllocatedBytes
        invoke(loaded, "record_loop", listOf(NumberValue.I32(SHORT_LOOP))).expect("short loop")
        val short = threads.currentThreadAllocatedBytes - beforeShort
        val beforeLong = threads.currentThreadAllocatedBytes
        invoke(loaded, "record_loop", listOf(NumberValue.I32(LONG_LOOP))).expect("long loop")
        val long = threads.currentThreadAllocatedBytes - beforeLong

        assertTrue(long - short < (LONG_LOOP - SHORT_LOOP).toLong() * GROWTH_BYTES_PER_CALL, "short $short bytes, long $long bytes")
    }

    private companion object {
        const val FIXTURE = "call_plans"
        const val WARM_UP_ROUNDS = 20
        const val SHORT_LOOP = 1_000
        const val LONG_LOOP = 100_000
        const val GROWTH_BYTES_PER_CALL = 8L

        val I32 = ValueType.Number(NumberType.I32)
        val I64 = ValueType.Number(NumberType.I64)
        val EXTERN = ValueType.Reference(ReferenceType.RefNull(AbstractHeapType.Extern))
        val IMPORTS: List<Pair<String, FunctionType?>> = listOf(
            "one" to null,
            "four" to FunctionType(ResultType(List(4) { I32 }), ResultType(emptyList())),
            "nine" to FunctionType(ResultType(List(9) { I32 }), ResultType(listOf(I32, I32))),
            "mixed" to FunctionType(ResultType(listOf(I32, EXTERN, I64)), ResultType(listOf(EXTERN, I32))),
            "record" to null,
            "reenter" to FunctionType(ResultType(listOf(I32)), ResultType(listOf(I32))),
            "tail_target" to FunctionType(ResultType(listOf(I32)), ResultType(listOf(I32))),
        )
    }
}
