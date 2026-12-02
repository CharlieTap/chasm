package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.integration.TestRunner
import io.github.charlietap.chasm.integration.assertTrapped
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.join
import io.github.charlietap.chasm.integration.runner
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull

class EntryGroupsTest {

    @Test
    fun `an indirect call reaches each function of its own type`() = integrationTest(FIXTURE) {
        val runner = runner()

        assertEquals(6, call(runner, "call_a", A1, 5), engine.name())
        assertEquals(7, call(runner, "call_a", A2, 5), engine.name())
        assertEquals(15, call(runner, "call_b", B1, 5), engine.name())
        assertEquals(25, call(runner, "call_b", B2, 5), engine.name())
    }

    @Test
    fun `an indirect call traps on a function of another type with the same entry shape`() = integrationTest(FIXTURE) {
        val runner = runner()

        assertTrapped(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, invoke(runner, "call_a", B1, 5), engine.name())
        assertTrapped(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, invoke(runner, "call_b", A2, 5), engine.name())
        assertTrapped(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, invoke(runner, "tail_a", B2, 5), engine.name())
        assertTrapped(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, invoke(runner, "pair_a", P2, 5), engine.name())
    }

    @Test
    fun `an indirect call accepts a subtype and traps on a supertype`() = integrationTest(FIXTURE) {
        val runner = runner()

        assertEquals(101, call(runner, "call_va", V1, 1), engine.name())
        assertEquals(201, call(runner, "call_va", V2, 1), engine.name())
        assertEquals(201, call(runner, "call_vb", V2, 1), engine.name())
        assertTrapped(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, invoke(runner, "call_vb", V1, 1), engine.name())
        assertTrapped(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, invoke(runner, "call_va", A1, 1), engine.name())
    }

    @Test
    fun `tail calls and reference calls reach the function they name`() = integrationTest(FIXTURE) {
        val runner = runner()

        assertEquals(7, call(runner, "tail_a", A2, 5), engine.name())
        assertEquals(15, call(runner, "tail_b", B1, 5), engine.name())
        assertEquals(25, call(runner, "ref_b", 0, 5), engine.name())
        assertEquals(7, call(runner, "tail_ref_a", 0, 5), engine.name())
    }

    @Test
    fun `several results arrive from each function of a shared entry shape`() = integrationTest(FIXTURE) {
        val runner = runner()

        assertEquals(7, call(runner, "pair_a", P1, 7), engine.name())
        assertEquals(11007, call(runner, "pair_b", P2, 7), engine.name())
    }

    @Test
    fun `a function called through a shared table runs in the instance that defines it`() = integrationTest(FIXTURE) {
        val owner = runner()
        val table = assertNotNull(owner.exports().expect("owner exports").table("table"), engine.name())
        val first = join(owner, PEER_FIXTURE, listOf(Import("owner", "table", table)))
        val second = join(owner, PEER_FIXTURE, listOf(Import("owner", "table", table)))
        assertIs<ChasmResult.Success<*>>(first.invoke("set_bias", listOf(NumberValue.I32(1000))), engine.name())
        assertIs<ChasmResult.Success<*>>(second.invoke("set_bias", listOf(NumberValue.I32(2000))), engine.name())
        assertIs<ChasmResult.Success<*>>(first.invoke("install", listOf(NumberValue.I32(8), NumberValue.I32(9))), engine.name())
        assertIs<ChasmResult.Success<*>>(second.invoke("install", listOf(NumberValue.I32(10), NumberValue.I32(11))), engine.name())

        assertEquals(1005, call(second, "call_a", 8, 5), engine.name())
        assertEquals(2005, call(first, "call_a", 10, 5), engine.name())
        assertEquals(2005, call(second, "call_a", 10, 5), engine.name())
        assertEquals(-995, call(second, "call_b", 9, 5), engine.name())
        assertEquals(1005, call(second, "tail_a", 8, 5), engine.name())
        assertEquals(1005, call(owner, "call_a", 8, 5), engine.name())
        assertEquals(-1995, call(owner, "call_b", 11, 5), engine.name())
        assertEquals(2005, call(owner, "tail_a", 10, 5), engine.name())
        assertEquals(7, call(first, "call_a", A2, 5), engine.name())
        assertTrapped(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, invoke(first, "call_a", 9, 5), engine.name())
        assertTrapped(TrapReason.INDIRECT_CALL_TYPE_MISMATCH, invoke(owner, "call_b", 8, 5), engine.name())
    }

    @Test
    fun `eight fixed sites of eight function types each reach their own function`() = integrationTest(DISPATCH_FIXTURE) {
        val runner = runner()

        assertEquals(FIXED_SITES_SUM * FIXED_ROUNDS, call(runner, "fixed", FIXED_ROUNDS, 0), engine.name())
    }

    @Test
    fun `one site reaches three rotating compatible targets`() = integrationTest(DISPATCH_FIXTURE) {
        val runner = runner()
        val results = assertIs<ChasmResult.Success<List<ExecutionValue>>>(runner.invoke("varying", listOf(NumberValue.I32(ROTATIONS)))).result

        assertEquals(ROTATIONS, assertIs<NumberValue.I32>(results.single()).value, engine.name())
    }

    @Test
    fun `a site over a wide group of erased signatures reaches its subtype target`() = integrationTest(WIDE_SUBTYPE_FIXTURE) {
        val runner = runner()

        assertEquals(WIDE_SUBTYPE_RESULT, call(runner, "one", WIDE_SUBTYPE_ROUNDS, 0), engine.name())
    }

    private fun call(
        runner: TestRunner,
        function: String,
        element: Int,
        argument: Int,
    ): Int {

        val results = assertIs<ChasmResult.Success<List<ExecutionValue>>>(invoke(runner, function, element, argument)).result

        return assertIs<NumberValue.I32>(results.single()).value
    }

    private fun invoke(
        runner: TestRunner,
        function: String,
        element: Int,
        argument: Int,
    ) = runner.invoke(function, listOf(NumberValue.I32(element), NumberValue.I32(argument)))

    private companion object {
        const val FIXTURE = "entry_groups"
        const val PEER_FIXTURE = "entry_groups_peer"
        const val DISPATCH_FIXTURE = "entry_dispatch"
        const val WIDE_SUBTYPE_FIXTURE = "entry_wide_subtype"
        const val FIXED_SITES_SUM = 36
        const val FIXED_ROUNDS = 3
        const val ROTATIONS = 7
        const val WIDE_SUBTYPE_ROUNDS = 3
        const val WIDE_SUBTYPE_RESULT = 1_123
        const val A1 = 0
        const val A2 = 1
        const val B1 = 2
        const val B2 = 3
        const val V1 = 4
        const val V2 = 5
        const val P1 = 6
        const val P2 = 7
    }
}
