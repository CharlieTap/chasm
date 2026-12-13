package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.functionReference
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Function
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.UnboxedCall
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.fixture.type.functionType
import io.github.charlietap.chasm.fixture.type.i32ValueType
import io.github.charlietap.chasm.fixture.type.resultType
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.HostModuleInstance
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.writeI32
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.runner
import kotlin.contextOf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs

class FunctionReentryTest {

    @Test
    fun `a function called again from a host function keeps the values of both calls`() = integrationTest(FIXTURE) {

        lateinit var instance: Instance
        val runner = runner { store ->
            val reenter = function(
                store,
                functionType(params = resultType(listOf(i32ValueType())), results = resultType(listOf(i32ValueType()))),
                HostFunction { parameters, results ->
                    val inner = function(instance, "countdown")(listOf(NumberValue.I32(parameters.readI32(0)))).expect("inner call")
                    results.writeI32(0, assertIs<NumberValue.I32>(inner.single()).value)
                },
            )
            listOf(Import("env", "reenter", reenter))
        }
        instance = runner.instance().expect("instance")
        val countdown = function(instance, "countdown")

        assertEquals(ChasmResult.Success(listOf(NumberValue.I32(4))), countdown(listOf(NumberValue.I32(4))), engine.name())
    }

    @Test
    fun `a call object entered again from a host function keeps the values of both calls`() = integrationTest(FIXTURE) {

        lateinit var countdown: UnboxedCall
        val runner = runner { store ->
            val reenter = function(
                store,
                functionType(params = resultType(listOf(i32ValueType())), results = resultType(listOf(i32ValueType()))),
                HostFunction { parameters, results ->
                    countdown.writeI32(0, parameters.readI32(0))
                    countdown().expect("inner call")
                    results.writeI32(0, countdown.readI32(0))
                },
            )
            listOf(Import("env", "reenter", reenter))
        }
        countdown = function(runner.instance().expect("instance"), "countdown").unboxed()

        countdown.writeI32(0, 4)
        countdown().expect("outer call")

        assertEquals(4, countdown.readI32(0), engine.name())
    }

    @Test
    fun `a call object entered again with other references keeps the references of both calls`() = integrationTest(FIXTURE) {

        lateinit var countdownSwap: UnboxedCall
        val innerReferences = mutableListOf<Any?>()
        val runner = runner { store ->
            val reenter = function(
                store,
                functionType(params = resultType(listOf(i32ValueType())), results = resultType(listOf(i32ValueType()))),
                HostFunction { parameters, results ->
                    countdownSwap.writeI32(0, parameters.readI32(0))
                    countdownSwap.writeReference(1, "inner first")
                    countdownSwap.writeReference(2, "inner second")
                    countdownSwap().expect("inner call")
                    innerReferences += countdownSwap.takeReference(0)
                    innerReferences += countdownSwap.takeReference(1)
                    results.writeI32(0, countdownSwap.readI32(2))
                },
            )
            listOf(Import("env", "reenter", reenter))
        }
        countdownSwap = function(runner.instance().expect("instance"), "countdown_swap").unboxed()

        countdownSwap.writeI32(0, 1)
        countdownSwap.writeReference(1, "outer first")
        countdownSwap.writeReference(2, "outer second")
        countdownSwap().expect("outer call")

        assertEquals(listOf<Any?>("inner second", "inner first"), innerReferences, engine.name())
        assertEquals("outer second", countdownSwap.takeReference(0), engine.name())
        assertEquals("outer first", countdownSwap.takeReference(1), engine.name())
        assertEquals(1, countdownSwap.readI32(2), engine.name())
    }

    @Test
    fun `a host function observes the instance a function reference was called through`() = integrationTest(FIXTURE) {

        val callers = mutableListOf<Instance>()
        lateinit var reenter: Function
        val runner = runner { store ->
            reenter = function(
                store,
                functionType(params = resultType(listOf(i32ValueType())), results = resultType(listOf(i32ValueType()))),
                HostFunction { parameters, results ->
                    callers += contextOf<HostModuleInstance>().instance
                    results.writeI32(0, parameters.readI32(0))
                },
            )
            listOf(Import("env", "reenter", reenter))
        }
        val instance = runner.instance().expect("instance")

        assertEquals(ChasmResult.Success(listOf(NumberValue.I32(9))), function(instance, functionReference(reenter))(listOf(NumberValue.I32(9))), engine.name())
        assertEquals(listOf(instance), callers, engine.name())
    }

    @Test
    fun `an exported host function observes the instance it was looked up on`() = integrationTest(FIXTURE) {

        val callers = mutableListOf<Instance>()
        val runner = runner { store ->
            val reenter = function(
                store,
                functionType(params = resultType(listOf(i32ValueType())), results = resultType(listOf(i32ValueType()))),
                HostFunction { parameters, results ->
                    callers += contextOf<HostModuleInstance>().instance
                    results.writeI32(0, parameters.readI32(0))
                },
            )
            listOf(Import("env", "reenter", reenter))
        }
        val instance = runner.instance().expect("instance")

        assertEquals(ChasmResult.Success(listOf(NumberValue.I32(9))), function(instance, "reenter")(listOf(NumberValue.I32(9))), engine.name())
        assertEquals(listOf(instance), callers, engine.name())
    }

    @Test
    fun `a host function that belongs to no instance cannot be called`() = integrationTest(FIXTURE) {

        lateinit var reenter: Function
        val runner = runner { store ->
            reenter = function(
                store,
                functionType(params = resultType(listOf(i32ValueType())), results = resultType(listOf(i32ValueType()))),
                HostFunction { parameters, results -> results.writeI32(0, parameters.readI32(0)) },
            )
            listOf(Import("env", "reenter", reenter))
        }
        runner.instance().expect("instance")

        assertFailsWith<IllegalStateException>(engine.name()) { reenter(listOf(NumberValue.I32(1))) }
        assertFailsWith<IllegalStateException>(engine.name()) { reenter() }
        assertFailsWith<IllegalStateException>(engine.name()) { reenter.unboxed() }
    }

    private companion object {
        const val FIXTURE = "function_reentry"
    }
}
