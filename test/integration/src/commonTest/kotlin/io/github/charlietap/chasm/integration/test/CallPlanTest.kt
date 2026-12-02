package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.HostStack
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.readI64
import io.github.charlietap.chasm.host.readReference
import io.github.charlietap.chasm.host.writeI32
import io.github.charlietap.chasm.host.writeReference
import io.github.charlietap.chasm.integration.COMPILED
import io.github.charlietap.chasm.integration.assertTrapped
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.join
import io.github.charlietap.chasm.integration.runner
import io.github.charlietap.chasm.type.AbstractHeapType
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.ResultType
import io.github.charlietap.chasm.type.ValueType
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class CallPlanTest {

    @Test
    fun `a typed indirect loop that always hits sums every call`() = integrationTest(FIXTURE) {

        val runner = runner { store -> CallScenario(store).imports }

        assertEquals(listOf(NumberValue.I32(EXPECTED_HITS)), runner.invoke("typed_hits", listOf(NumberValue.I32(HIT_CALLS))).expect("typed_hits"), engine.name())
    }

    @Test
    fun `a function of an equal type declared by another instance is called through the table`() = integrationTest(FIXTURE) {

        val runner = runner { store -> CallScenario(store).imports }
        val table = checkNotNull(runner.exports().expect("exports").table("calls"))
        join(runner, CALLEE, listOf(Import("a", "calls", table))).instance().expect("callee instantiates")

        assertEquals(listOf(NumberValue.I32(20)), runner.invoke("typed_at", listOf(NumberValue.I32(1), NumberValue.I32(5))).expect("typed_at"), engine.name())
        assertEquals(listOf(NumberValue.I32(10)), runner.invoke("typed_at", listOf(NumberValue.I32(0), NumberValue.I32(5))).expect("typed_at"), engine.name())
    }

    @Test
    fun `a typed indirect call to a function of another type traps`() = integrationTest(FIXTURE) {

        val runner = runner { store -> CallScenario(store).imports }

        assertTrapped(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, runner.invoke("wrong_type_loop", listOf(NumberValue.I32(3))), engine.name())
    }

    @Test
    fun `imports of one and four and nine parameters read every parameter at its position`() = integrationTest(FIXTURE) {

        lateinit var scenario: CallScenario
        val runner = runner { store -> CallScenario(store).also { created -> scenario = created }.imports }

        val result = runner.invoke("arities", listOf(NumberValue.I32(10))).expect("arities")

        assertEquals(listOf(10), scenario.oneParameters, engine.name())
        assertEquals(listOf(10, 11, 12, 13), scenario.fourParameters, engine.name())
        assertEquals((10..18).toList(), scenario.nineParameters, engine.name())
        assertEquals(listOf(NumberValue.I32(NINE_FIRST_RESULT - NINE_SECOND_RESULT)), result, engine.name())
    }

    @Test
    fun `an import mixing numbers and references reads and writes each documented position`() = integrationTest(FIXTURE) {

        lateinit var scenario: CallScenario
        val runner = runner { store -> CallScenario(store).also { created -> scenario = created }.imports }

        val result = runner.invoke("mixed", listOf(ReferenceValue.Extern(SENTINEL))).expect("mixed")

        assertEquals(7, scenario.mixedNumber, engine.name())
        assertSame(SENTINEL, scenario.mixedReference, engine.name())
        assertEquals(9L, scenario.mixedWide, engine.name())
        assertEquals(listOf(ReferenceValue.Extern(RESULT_SENTINEL), NumberValue.I32(MIXED_RESULT)), result, engine.name())
    }

    @Test
    fun `a host function that calls back into the guest mid bridge gets the inner result`() = integrationTest(FIXTURE) {

        lateinit var scenario: CallScenario
        val runner = runner { store -> CallScenario(store).also { created -> scenario = created }.imports }
        scenario.instance = runner.instance().expect("instantiates")

        val result = runner.invoke("outer", listOf(NumberValue.I32(4))).expect("outer")

        assertEquals(listOf(NumberValue.I32(5)), result, engine.name())
        assertEquals(listOf(4, 104), scenario.recorded, engine.name())
    }

    @Test
    fun `one guest activation lends the same stack to every host call and a reentrant activation another`() = integrationTest(FIXTURE) {

        lateinit var scenario: CallScenario
        val runner = runner { store -> CallScenario(store).also { created -> scenario = created }.imports }
        scenario.instance = runner.instance().expect("instantiates")

        runner.invoke("record_loop", listOf(NumberValue.I32(LOOP_CALLS))).expect("record_loop")
        val loopStacks = scenario.recordStacks.toList()
        scenario.recordStacks.clear()
        runner.invoke("outer", listOf(NumberValue.I32(1))).expect("outer")

        assertEquals(LOOP_CALLS, loopStacks.size, engine.name())
        if (engine.name() == COMPILED) {
            assertTrue(loopStacks.all { stack -> stack === loopStacks.first() }, engine.name())
            assertNotSame(scenario.recordStacks[0], scenario.recordStacks[1], engine.name())
        }
    }

    @Test
    fun `a tail call keeps its own arguments while its target reenters the guest`() = integrationTest(FIXTURE) {

        lateinit var scenario: CallScenario
        val runner = runner { store -> CallScenario(store).also { created -> scenario = created }.imports }
        scenario.instance = runner.instance().expect("instantiates")

        val result = runner.invoke("owned_tail", listOf(NumberValue.I32(10))).expect("owned_tail")

        assertEquals(listOf(12, 12), scenario.tailArguments, engine.name())
        assertEquals(listOf(11, 110), scenario.recorded, engine.name())
        assertEquals(listOf(NumberValue.I32(13)), result, engine.name())
    }

    private class CallScenario(
        store: Store,
    ) {

        lateinit var instance: Instance
        val oneParameters = ArrayList<Int>()
        val fourParameters = ArrayList<Int>()
        val nineParameters = ArrayList<Int>()
        var mixedNumber = 0
        var mixedReference: Any? = null
        var mixedWide = 0L
        val recorded = ArrayList<Int>()
        val recordStacks = ArrayList<HostStack>()
        val tailArguments = ArrayList<Int>()

        private val one = HostFunction { parameters, _ -> oneParameters += parameters.readI32(0) }

        private val four = HostFunction { parameters, _ -> (0 until 4).forEach { index -> fourParameters += parameters.readI32(index) } }

        private val nine = HostFunction { parameters, results ->
            (0 until 9).forEach { index -> nineParameters += parameters.readI32(index) }
            results.writeI32(0, NINE_FIRST_RESULT)
            results.writeI32(1, NINE_SECOND_RESULT)
        }

        private val mixed = HostFunction { parameters, results ->
            mixedNumber = parameters.readI32(0)
            mixedReference = parameters.readReference(1)
            mixedWide = parameters.readI64(2)
            results.writeReference(0, RESULT_SENTINEL)
            results.writeI32(1, MIXED_RESULT)
        }

        private val record = HostFunction { parameters, _ ->
            recorded += parameters.readI32(0)
            recordStacks += contextOf<HostStack>()
        }

        private val reenter = HostFunction { parameters, results ->
            val inner = invoke(instance, "inner", listOf(NumberValue.I32(parameters.readI32(0)))).expect("inner")
            results.writeI32(0, (inner.single() as NumberValue.I32).value)
        }

        private val tailTarget = HostFunction { parameters, results ->
            val argument = parameters.readI32(0)
            tailArguments += argument
            invoke(instance, "inner", listOf(NumberValue.I32(argument - 2))).expect("inner")
            tailArguments += parameters.readI32(0)
            results.writeI32(0, argument + 1)
        }

        val imports = listOf(
            Import("env", "one", function(store, functionType(listOf(I32), emptyList()), one)),
            Import("env", "four", function(store, functionType(List(4) { I32 }, emptyList()), four)),
            Import("env", "nine", function(store, functionType(List(9) { I32 }, listOf(I32, I32)), nine)),
            Import("env", "mixed", function(store, functionType(listOf(I32, EXTERN, I64), listOf(EXTERN, I32)), mixed)),
            Import("env", "record", function(store, functionType(listOf(I32), emptyList()), record)),
            Import("env", "reenter", function(store, functionType(listOf(I32), listOf(I32)), reenter)),
            Import("env", "tail_target", function(store, functionType(listOf(I32), listOf(I32)), tailTarget)),
        )
    }

    private companion object {
        const val FIXTURE = "call_plans"
        const val CALLEE = "call_plans_callee"
        const val HIT_CALLS = 1_000
        const val EXPECTED_HITS = 1_251_000
        const val LOOP_CALLS = 1_000
        const val NINE_FIRST_RESULT = 50
        const val NINE_SECOND_RESULT = 8
        const val MIXED_RESULT = 21

        val SENTINEL = Any()
        val RESULT_SENTINEL = Any()
        val I32 = ValueType.Number(NumberType.I32)
        val I64 = ValueType.Number(NumberType.I64)
        val EXTERN = ValueType.Reference(ReferenceType.RefNull(AbstractHeapType.Extern))

        fun functionType(
            parameters: List<ValueType>,
            results: List<ValueType>,
        ): FunctionType {
            return FunctionType(ResultType(parameters), ResultType(results))
        }
    }
}
