package io.github.charlietap.chasm.compiled.code

import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.error.Trap
import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue.F32
import io.github.charlietap.chasm.embedding.value.NumberValue.F64
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import io.github.charlietap.chasm.embedding.store as interpreterStore

class ForcedSplitExecutionTest {

    @Test
    fun `every exception liveness shape split after one and three instructions returns what the interpreter returns`() {
        assertSplitsMatchInterpreter(EXCEPTION_LIVENESS, EXCEPTION_LIVENESS_CALLS)
    }

    @Test
    fun `every slot kind join split after one and three instructions returns what the interpreter returns`() {
        assertSplitsMatchInterpreter(SLOT_KIND_JOINS, SLOT_KIND_JOIN_CALLS)
    }

    @Test
    fun `every self tail call inside and outside a try region split after one and three instructions returns what the interpreter returns`() {
        assertSplitsMatchInterpreter(SELF_TAIL_CALLS, SELF_TAIL_CALL_CALLS)
    }

    @Test
    fun `every local catch split after one and three instructions returns what the interpreter returns`() {
        assertSplitsMatchInterpreter(LOCAL_CATCHES, LOCAL_CATCH_CALLS)
    }

    @Test
    fun `every loop over a switch split after one and three instructions returns what the interpreter returns`() {
        assertSplitsMatchInterpreter(SWITCH_LOOPS, SWITCH_LOOP_CALLS)
    }

    @Test
    fun `a chunk cut again after its siblings were emitted runs every branch and traps at each site like the interpreter`() {

        val bytes = fixture(LATE_OVERFLOW)

        listOf(RuntimeConfig(), RuntimeConfig(stacktraces = true)).forEach { runtime ->
            val interpreted = runBlocking { instance(interpreterStore(runtime), module(bytes).expect("decodes")) }.expect("instantiates")
            val compiled = CompiledFixture(generateWithTrapSites(bytes, JvmOptions(runtime = runtime, splitInstructions = LATE_SPLIT, overflowingChunks = setOf(LATE_OVERFLOWING_CHUNK))))

            assertTrue(compiled.generated.classes.values.any { generated -> RECUT_MARKER in String(generated, Charsets.ISO_8859_1) }, "stacktraces ${runtime.stacktraces}")
            LATE_ARGUMENTS.forEach { argument ->
                assertEquals(function(interpreted, LATE_FUNCTION)(listOf(I32(argument))).expect("late"), compiled.call(LATE_FUNCTION, I32(argument)), "late($argument)")
            }
            LATE_TRAPS.forEach { argument ->
                val expected = trap(function(interpreted, LATE_FUNCTION)(listOf(I32(argument))))
                val actual = trap(compiled.invoke(LATE_FUNCTION, I32(argument)))
                assertEquals(expected.reason, actual.reason, "late($argument)")
                if (runtime.stacktraces) {
                    val expectedFrame = checkNotNull(expected.stackTrace).frames.first()
                    val actualFrame = checkNotNull(actual.stackTrace).frames.first()
                    assertEquals(expectedFrame.functionIndex to expectedFrame.wasmOffset, actualFrame.functionIndex to actualFrame.wasmOffset, "late($argument)")
                }
            }
        }
    }

    @Test
    fun `a trap reached through a chunk exit reports the offset of the trapping instruction`() {

        val compiled = CompiledFixture(generateWithTrapSites(fixture("split_sites"), JvmOptions(runtime = DIAGNOSTICS, splitInstructions = 3)))

        val trap = trap(compiled.invoke("exit_trap", I32(1)))

        assertTrue(compiled.generated.classes.values.any { generated -> CHUNK_MARKER in String(generated, Charsets.ISO_8859_1) })
        assertEquals(TrapReason.INTEGER_DIVIDE_BY_ZERO, trap.reason)
        assertEquals(listOf(0 to 0x5c), checkNotNull(trap.stackTrace).frames.map { frame -> frame.functionIndex to frame.wasmOffset })
    }

    @Test
    fun `a function forced into one chunk reports the offset of the trapping instruction`() {

        val compiled = CompiledFixture(generateWithTrapSites(fixture("split_sites"), JvmOptions(runtime = DIAGNOSTICS, splitInstructions = 1_000)))

        val trap = trap(compiled.invoke("exit_trap", I32(1)))

        assertTrue(compiled.generated.classes.values.any { generated -> "f0\$c0" in String(generated, Charsets.ISO_8859_1) })
        assertTrue(compiled.generated.classes.values.none { generated -> CHUNK_MARKER in String(generated, Charsets.ISO_8859_1) })
        assertEquals(listOf(0 to 0x5c), checkNotNull(trap.stackTrace).frames.map { frame -> frame.functionIndex to frame.wasmOffset })
    }

    @Test
    fun `a split function failing the stack check in its dispatcher reports an unknown source for that frame`() {

        val compiled = CompiledFixture(generateWithTrapSites(fixture("split_sites"), JvmOptions(runtime = DIAGNOSTICS, splitInstructions = 3)))

        val trap = trap(compiled.invoke("recurse", I32(0)))

        val frames = checkNotNull(trap.stackTrace).frames
        assertEquals(TrapReason.CALL_STACK_EXHAUSTED, trap.reason)
        assertEquals(1 to null, frames[0].functionIndex to frames[0].wasmOffset)
        assertEquals(1 to 0x79, frames[1].functionIndex to frames[1].wasmOffset)
    }

    @Test
    fun `a dispatcher over 512 entries and a jump table leaving its chunk return what the interpreter returns`() {

        val bytes = fixture(LARGE_TABLES)
        val interpreted = InterpretedFixture(bytes)
        val compiled = CompiledFixture(bytes, JvmOptions(splitInstructions = LARGE_TABLES_SPLIT))
        val classes = compiled.generated.classes.values.map { generated -> String(generated, Charsets.ISO_8859_1) }

        assertTrue(classes.any { generated -> LARGE_DISPATCHER_MARKER in generated })
        assertTrue(classes.any { generated -> JUMP_TABLE_CONSTANT_MARKER in generated })
        LARGE_TABLE_CALLS.forEach { (function, argument) ->
            assertEquals(interpreted.call(function, I32(argument)), compiled.call(function, I32(argument)), "$function($argument)")
        }
    }

    private fun trap(result: ChasmResult<*, *>): Trap {
        val error = assertIs<ChasmResult.Error<*>>(result).error
        return assertIs<ExecutionError.Trapped>(error).trap
    }

    private fun assertSplitsMatchInterpreter(
        name: String,
        calls: List<Pair<String, List<ExecutionValue>>>,
    ) {

        val bytes = fixture(name)
        val interpreted = InterpretedFixture(bytes)

        SPLITS.forEach { split ->
            val compiled = CompiledFixture(bytes, JvmOptions(splitInstructions = split))

            assertTrue(compiled.generated.classes.values.any { generated -> CHUNK_MARKER in String(generated, Charsets.ISO_8859_1) }, "$name split $split")
            calls.forEach { (function, arguments) ->
                val expected = interpreted.call(function, *arguments.toTypedArray())
                assertEquals(expected, compiled.call(function, *arguments.toTypedArray()), "$name $function$arguments split $split")
            }
        }
    }

    private companion object {
        const val EXCEPTION_LIVENESS = "exception_liveness"
        const val SLOT_KIND_JOINS = "slot_kind_joins"
        const val SELF_TAIL_CALLS = "self_tail_calls"
        const val LOCAL_CATCHES = "local_catches"
        const val SWITCH_LOOPS = "switch_loops"
        const val CHUNK_MARKER = "\$c1"
        const val LATE_OVERFLOW = "late_overflow"
        const val LATE_FUNCTION = "late"
        const val LATE_SPLIT = 8
        const val LATE_OVERFLOWING_CHUNK = 2
        const val RECUT_MARKER = "f0\$c4"
        val LATE_ARGUMENTS = listOf(0, 1, 2, 5, 6, 7, 8, 15)
        val LATE_TRAPS = listOf(100, 101, 102, 103, 104)
        val SPLITS = listOf(1, 3)
        val DIAGNOSTICS = RuntimeConfig(stacktraces = true)
        const val LARGE_TABLES = "large_tables"
        const val LARGE_TABLES_SPLIT = 3
        const val LARGE_DISPATCHER_MARKER = "f0\$c513"
        const val JUMP_TABLE_CONSTANT_MARKER = "f1\$longs"
        val LARGE_TABLE_CALLS = listOf(
            "chain" to 0,
            "chain" to 1,
            "chain" to -7,
            "switch" to 0,
            "switch" to 1,
            "switch" to 17,
            "switch" to 39,
            "switch" to 40,
            "switch" to 41,
            "switch" to -1,
        )

        val EXCEPTION_LIVENESS_CALLS = listOf(
            "handler_reads_local" to listOf(I32(1)),
            "handler_reads_local" to listOf(I32(0)),
            "reference_after" to listOf(I32(5)),
            "reference_after" to listOf(I32(0)),
            "result_reuse" to listOf(I32(1)),
            "result_reuse" to listOf(I32(0)),
            "nested_outer" to listOf(I32(2)),
            "nested_outer" to listOf(I32(0)),
            "between_calls" to listOf(I32(2)),
            "between_calls" to listOf(I32(1)),
            "between_calls" to listOf(I32(0)),
            "float_payload" to listOf(I32(3)),
            "float_payload" to listOf(I32(0)),
            "inner_region" to listOf(I32(1)),
            "inner_region" to listOf(I32(0)),
            "pinned_payload" to listOf(I32(4)),
            "pinned_payload" to listOf(I32(0)),
            "loop_in_try" to listOf(I32(1_000)),
        )

        val SLOT_KIND_JOIN_CALLS = listOf(
            "bits_first" to listOf(I32(1), F32(1.5f)),
            "bits_first" to listOf(I32(0), F32(1.5f)),
            "bits_last" to listOf(I32(1), F32(1.5f)),
            "bits_last" to listOf(I32(0), F32(1.5f)),
            "wide_bits_first" to listOf(I32(1), F64(1.5)),
            "wide_bits_first" to listOf(I32(0), F64(1.5)),
            "wide_bits_last" to listOf(I32(1), F64(1.5)),
            "wide_bits_last" to listOf(I32(0), F64(1.5)),
            "unknown_read" to listOf(I32(1), F32(1.5f)),
            "unknown_read" to listOf(I32(0), F32(1.5f)),
            "loop_carried" to listOf(I32(2), F32(1.5f)),
            "loop_carried" to listOf(I32(0), F32(1.5f)),
            "pinned_object" to listOf(I32(1), F32(1.5f)),
            "pinned_object" to listOf(I32(0), F32(1.5f)),
        )

        val SELF_TAIL_CALL_CALLS = listOf(
            "countdown" to listOf(I32(10), I32(0)),
            "countdown" to listOf(I32(0), I32(4)),
            "guarded" to listOf(I32(10), I32(0)),
            "guarded" to listOf(I32(0), I32(4)),
        )

        val LOCAL_CATCH_CALLS = listOf(
            "by_tag" to listOf(I32(5)),
            "by_catch_all" to listOf(I32(5)),
            "by_catch_ref" to listOf(I32(5)),
            "outer_by_tag" to listOf(I32(5)),
            "unraised" to listOf(I32(5)),
        )

        val SWITCH_LOOP_CALLS = listOf(
            "run" to listOf(I32(0), I32(3)),
            "run" to listOf(I32(0), I32(4)),
            "run" to listOf(I32(7), I32(1)),
        )
    }
}
