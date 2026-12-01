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

class CatchJoinTest {

    @Test
    fun `a handler label also reached by falling through receives both values`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(101), result(runner, "fallthrough", 0), engine.name())
        assertEquals(NumberValue.I32(42), result(runner, "fallthrough", 1), engine.name())
    }

    @Test
    fun `a handler label also reached by a branch receives every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(101), result(runner, "branch", 0), engine.name())
        assertEquals(NumberValue.I32(42), result(runner, "branch", 1), engine.name())
        assertEquals(NumberValue.I32(8), result(runner, "branch", 2), engine.name())
    }

    @Test
    fun `a handler label also reached by a branch from outside its try table receives every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(101), result(runner, "outside", 0), engine.name())
        assertEquals(NumberValue.I32(42), result(runner, "outside", 1), engine.name())
        assertEquals(NumberValue.I32(8), result(runner, "outside", 2), engine.name())
    }

    @Test
    fun `an f32 payload label also reached by a branch receives every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.F32(3.75f), result(runner, "float", 0), engine.name())
        assertEquals(NumberValue.F32(1.75f), result(runner, "float", 1), engine.name())
        assertEquals(NumberValue.F32(2.75f), result(runner, "float", 2), engine.name())
    }

    @Test
    fun `an i64 payload label also reached by a branch receives every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I64(101), result(runner, "wide", 0), engine.name())
        assertEquals(NumberValue.I64(42), result(runner, "wide", 1), engine.name())
        assertEquals(NumberValue.I64(8), result(runner, "wide", 2), engine.name())
    }

    @Test
    fun `an f64 payload label also reached by a branch receives every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.F64(3.75), result(runner, "double", 0), engine.name())
        assertEquals(NumberValue.F64(1.75), result(runner, "double", 1), engine.name())
        assertEquals(NumberValue.F64(2.75), result(runner, "double", 2), engine.name())
    }

    @Test
    fun `a handler label inside a loop takes caught branched and fallen through values on alternate iterations`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(2036), result(runner, "loop", 8), engine.name())
    }

    @Test
    fun `a payload that reaches its label as reinterpreted bits on the other path receives every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.F32(3.75f), result(runner, "reinterpreted", 0), engine.name())
        assertEquals(NumberValue.F32(1.75f), result(runner, "reinterpreted", 1), engine.name())
        assertEquals(NumberValue.F32(2.75f), result(runner, "reinterpreted", 2), engine.name())
    }

    @Test
    fun `a tag with one field of each number type joins the values that reach its label normally`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.F64(1000.0), result(runner, "fields", 0), engine.name())
        assertEquals(NumberValue.F64(10.0), result(runner, "fields", 1), engine.name())
        assertEquals(NumberValue.F64(100.0), result(runner, "fields", 2), engine.name())
    }

    @Test
    fun `a tag with a reference between number fields joins the values that reach its label normally`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(102), result(runner, "reference_field", 0), engine.name())
        assertEquals(NumberValue.I32(43), result(runner, "reference_field", 1), engine.name())
    }

    @Test
    fun `a negative zero thrown by a callee keeps its sign where it joins a branched value`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.F64(3.5), result(runner, "callee_double", 0), engine.name())
        assertEquals(NumberValue.F64(-0.0), result(runner, "callee_double", 1), engine.name())
        assertEquals(NumberValue.F64(2.5), result(runner, "callee_double", 2), engine.name())
    }

    @Test
    fun `a nan thrown by a callee keeps its bits where it joins a branched value`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(0x40600000), result(runner, "callee_nan_bits", 0), engine.name())
        assertEquals(NumberValue.I32(0x7fa00001), result(runner, "callee_nan_bits", 1), engine.name())
        assertEquals(NumberValue.I32(0x40200000), result(runner, "callee_nan_bits", 2), engine.name())
    }

    @Test
    fun `an exception caught by reference and rethrown reaches an outer label also reached by a branch`() = integrationTest(FIXTURE) {

        val runner = runner()

        assertEquals(NumberValue.I32(101), result(runner, "rethrown", 0), engine.name())
        assertEquals(NumberValue.I32(42), result(runner, "rethrown", 1), engine.name())
        assertEquals(NumberValue.I32(8), result(runner, "rethrown", 2), engine.name())
    }

    private fun result(
        runner: TestRunner,
        function: String,
        argument: Int,
    ): ExecutionValue {
        return assertIs<ChasmResult.Success<List<ExecutionValue>>>(runner.invoke(function, listOf(NumberValue.I32(argument)))).result.single()
    }

    private companion object {
        const val FIXTURE = "catch_join"
    }
}
