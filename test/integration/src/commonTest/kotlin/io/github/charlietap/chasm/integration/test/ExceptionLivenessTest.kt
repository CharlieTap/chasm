package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.integration.TestRunner
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.runner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ExceptionLivenessTest {

    @Test
    fun `a local written before the try and read only in the handler keeps its value`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(11), result(runner, "handler_reads_local", 1), engine.name())
        assertEquals(NumberValue.I32(0), result(runner, "handler_reads_local", 0), engine.name())
    }

    @Test
    fun `a caught exception reference is still set after the handler`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(6), result(runner, "reference_after", 5), engine.name())
        assertEquals(NumberValue.I32(0), result(runner, "reference_after", 0), engine.name())
    }

    @Test
    fun `a handler reads the value a slot held before the raising call that would have overwritten it`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(7), result(runner, "result_reuse", 1), engine.name())
        assertEquals(NumberValue.I32(100), result(runner, "result_reuse", 0), engine.name())
    }

    @Test
    fun `an outer handler reads a slot the inner try body writes`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(5), result(runner, "nested_outer", 2), engine.name())
        assertEquals(NumberValue.I32(0), result(runner, "nested_outer", 0), engine.name())
    }

    @Test
    fun `a handler reads a slot written between two raising calls`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(1), result(runner, "between_calls", 2), engine.name())
        assertEquals(NumberValue.I32(21), result(runner, "between_calls", 1), engine.name())
        assertEquals(NumberValue.I32(0), result(runner, "between_calls", 0), engine.name())
    }

    @Test
    fun `a float payload caught by reference joins a slot written before the try`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(9), result(runner, "float_payload", 3), engine.name())
        assertEquals(NumberValue.I32(0), result(runner, "float_payload", 0), engine.name())
    }

    @Test
    fun `a try region inside one straight line block keeps the values around it`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(101), result(runner, "inner_region", 0), engine.name())
        assertEquals(NumberValue.I32(2), result(runner, "inner_region", 1), engine.name())
    }

    @Test
    fun `a float payload delivered into a slot pinned to integer bits reads back as the float`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(4.0f.toRawBits()), result(runner, "pinned_payload", 4), engine.name())
        assertEquals(NumberValue.I32(1), result(runner, "pinned_payload", 0), engine.name())
    }

    @Test
    fun `a throw ending a thousand iterations of a loop inside a try keeps the sum`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(499_501), result(runner, "loop_in_try", 1_000), engine.name())
    }

    private fun result(
        runner: TestRunner,
        function: String,
        argument: Int,
    ): ExecutionValue {
        return assertIs<ChasmResult.Success<List<ExecutionValue>>>(runner.invoke(function, listOf(NumberValue.I32(argument)))).result.single()
    }

    private companion object {
        const val FIXTURE = "exception_liveness"
    }
}
