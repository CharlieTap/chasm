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

class SlotKindJoinTest {

    @Test
    fun `a float join whose first predecessor writes the raw bits reads every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        val bits = NumberValue.F32(Float.fromBits(0x40400001))
        assertEquals(bits, result(runner, "bits_first", NumberValue.F32(1.5f), condition = 1), engine.name())
        assertEquals(NumberValue.F32(5.0f), result(runner, "bits_first", NumberValue.F32(1.5f), condition = 0), engine.name())
    }

    @Test
    fun `a float join whose last predecessor writes the raw bits reads every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        val bits = NumberValue.F32(Float.fromBits(0x40400001))
        assertEquals(bits, result(runner, "bits_last", NumberValue.F32(1.5f), condition = 1), engine.name())
        assertEquals(NumberValue.F32(5.0f), result(runner, "bits_last", NumberValue.F32(1.5f), condition = 0), engine.name())
    }

    @Test
    fun `a double join whose first predecessor writes the raw bits reads every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        val bits = NumberValue.F64(Double.fromBits(0x4008000000000001))
        assertEquals(bits, result(runner, "wide_bits_first", NumberValue.F64(1.5), condition = 1), engine.name())
        assertEquals(NumberValue.F64(5.0), result(runner, "wide_bits_first", NumberValue.F64(1.5), condition = 0), engine.name())
    }

    @Test
    fun `a double join whose last predecessor writes the raw bits reads every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        val bits = NumberValue.F64(Double.fromBits(0x4008000000000001))
        assertEquals(bits, result(runner, "wide_bits_last", NumberValue.F64(1.5), condition = 1), engine.name())
        assertEquals(NumberValue.F64(5.0), result(runner, "wide_bits_last", NumberValue.F64(1.5), condition = 0), engine.name())
    }

    @Test
    fun `a joined slot read by a call and by a copy passes the same value to both`() = integrationTest(FIXTURE) {

        val runner = runner()

        val bits = NumberValue.F32(Float.fromBits(0x40400001))
        assertEquals(bits, result(runner, "unknown_read", NumberValue.F32(1.5f), condition = 1), engine.name())
        assertEquals(NumberValue.F32(5.0f), result(runner, "unknown_read", NumberValue.F32(1.5f), condition = 0), engine.name())
    }

    @Test
    fun `a slot written as bits on the back edge and read as a float at the loop head keeps every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        val bits = NumberValue.F32(Float.fromBits(0x40900001))
        assertEquals(bits, result(runner, "loop_carried", NumberValue.F32(1.5f), condition = 2), engine.name())
        assertEquals(NumberValue.F32(2.5f), result(runner, "loop_carried", NumberValue.F32(1.5f), condition = 0), engine.name())
    }

    @Test
    fun `a float join in a slot that also held a reference reads every value`() = integrationTest(FIXTURE) {

        val runner = runner()

        val bits = NumberValue.F32(Float.fromBits(0x40400001))
        assertEquals(bits, result(runner, "pinned_object", NumberValue.F32(1.5f), condition = 1), engine.name())
        assertEquals(NumberValue.F32(5.0f), result(runner, "pinned_object", NumberValue.F32(1.5f), condition = 0), engine.name())
    }

    private fun result(
        runner: TestRunner,
        function: String,
        value: ExecutionValue,
        condition: Int,
    ): ExecutionValue {
        return assertIs<ChasmResult.Success<List<ExecutionValue>>>(runner.invoke(function, listOf(NumberValue.I32(condition), value))).result.single()
    }

    private companion object {
        const val FIXTURE = "slot_kind_joins"
    }
}
