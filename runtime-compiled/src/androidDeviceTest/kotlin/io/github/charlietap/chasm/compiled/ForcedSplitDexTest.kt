package io.github.charlietap.chasm.compiled

import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.compiler.backend.dex.DexOptions
import io.github.charlietap.chasm.compiler.backend.dex.abi.ART_BYTE_ARRAY_BASE_OFFSET
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.compiler.frontend.diagnostic.TrapSiteTables
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.decoder.WasmFunctionBodyOffsets
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.error.Trap
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue.F32
import io.github.charlietap.chasm.embedding.value.NumberValue.F64
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.parallel.coroutines.CallerParticipatingParallelTaskExecutor
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.sync.Semaphore
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import io.github.charlietap.chasm.embedding.module as interpretedModule
import io.github.charlietap.chasm.embedding.store as interpreterStore

class ForcedSplitDexTest {

    @Test
    fun every_exception_liveness_shape_split_after_one_and_three_instructions_returns_what_the_interpreter_returns() {
        assertSplitsMatchInterpreter(EXCEPTION_LIVENESS, EXCEPTION_LIVENESS_CALLS)
    }

    @Test
    fun every_slot_kind_join_split_after_one_and_three_instructions_returns_what_the_interpreter_returns() {
        assertSplitsMatchInterpreter(SLOT_KIND_JOINS, SLOT_KIND_JOIN_CALLS)
    }

    @Test
    fun every_self_tail_call_inside_and_outside_a_try_region_split_after_one_and_three_instructions_returns_what_the_interpreter_returns() {
        assertSplitsMatchInterpreter(SELF_TAIL_CALLS, SELF_TAIL_CALL_CALLS)
    }

    @Test
    fun every_local_catch_split_after_one_and_three_instructions_returns_what_the_interpreter_returns() {
        assertSplitsMatchInterpreter(LOCAL_CATCHES, LOCAL_CATCH_CALLS)
    }

    @Test
    fun a_chunk_cut_again_after_its_siblings_were_emitted_runs_every_branch_and_traps_at_each_site_like_the_interpreter() {

        val bytes = resourceBytes("modules/$LATE_OVERFLOW.wasm")

        listOf(RuntimeConfig(), RuntimeConfig(stacktraces = true)).forEach { runtime ->
            val interpreted = runBlocking { instance(interpreterStore(runtime), interpretedModule(bytes).expect("decodes")) }.expect("instantiates")
            val className = dexClassName()
            val lowered = lower(bytes, className, LATE_SPLIT, runtime, setOf(LATE_OVERFLOWING_CHUNK))
            val loaded = module(DexInput.memory(lowered.dex, lowered.resources), className).expect("loads")
            val compiled = runBlocking { instance(store(loaded), loaded) }.expect("instantiates")

            assertTrue(lowered.dex.any { dex -> RECUT_MARKER in String(dex, Charsets.ISO_8859_1) }, "stacktraces ${runtime.stacktraces}")
            LATE_ARGUMENTS.forEach { argument ->
                val arguments = listOf(I32(argument))
                assertEquals(invoke(interpreted, LATE_FUNCTION, arguments).expect("late"), invoke(compiled, LATE_FUNCTION, arguments).expect("late"), "late($argument)")
            }
            LATE_TRAPS.forEach { argument ->
                val arguments = listOf(I32(argument))
                val expected = trap(invoke(interpreted, LATE_FUNCTION, arguments))
                val actual = trap(invoke(compiled, LATE_FUNCTION, arguments))
                assertEquals(expected.reason, actual.reason, "late($argument)")
                if (runtime.stacktraces) {
                    val expectedFrame = checkNotNull(expected.stackTrace).frames.first()
                    val actualFrame = checkNotNull(actual.stackTrace).frames.first()
                    assertEquals(expectedFrame.functionIndex to expectedFrame.wasmOffset, actualFrame.functionIndex to actualFrame.wasmOffset, "late($argument)")
                }
            }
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

        val bytes = resourceBytes("modules/$name.wasm")
        val interpreted = runBlocking { instance(interpreterStore(), interpretedModule(bytes).expect("decodes")) }.expect("instantiates")

        SPLITS.forEach { split ->
            val className = dexClassName()
            val lowered = lower(bytes, className, split)
            val loaded = module(DexInput.memory(lowered.dex, lowered.resources), className).expect("loads")
            val compiled = runBlocking { instance(store(loaded), loaded) }.expect("instantiates")

            assertTrue(lowered.dex.any { dex -> CHUNK_MARKER in String(dex, Charsets.ISO_8859_1) }, "$name split $split")
            calls.forEach { (function, arguments) ->
                val expected = invoke(interpreted, function, arguments).expect(function)
                assertEquals(expected, invoke(compiled, function, arguments).expect(function), "$name $function$arguments split $split")
            }
        }
    }

    private fun lower(
        bytes: ByteArray,
        className: String,
        split: Int,
        runtime: RuntimeConfig = RuntimeConfig(),
        overflowingChunks: Set<Int> = emptySet(),
    ): LoweredDex {

        val config = ModuleConfig()
        val decoded = WasmModuleDecoder(config, bytes).getOrElse { failure -> error("$failure") }
        val module = WasmModuleValidator(config, decoded).getOrElse { failure -> error("$failure") }
        val code = ModuleCompiler(module, module.typeResolver(), recordProvenance = runtime.stacktraces, devirtualiseIndirectCalls = false)
            .getOrElse { failure -> error("$failure") }
        val executor = CallerParticipatingParallelTaskExecutor(Dispatchers.Default, Semaphore(LOWERING_WORKERS))
        val options = DexOptions(
            entryClass = className,
            runtime = runtime,
            byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET,
            splitInstructions = split,
            overflowingChunks = overflowingChunks,
        )
        val sites = if (runtime.stacktraces) {
            TrapSiteTables(module, code, WasmFunctionBodyOffsets(config, bytes))
                .mapValues { (_, table) -> FunctionTrapSites(chunkStarts = IntArray(0), offsets = table.offsets, memories = table.memories) }
        } else {
            emptyMap()
        }

        return lowerDex(module, code, options, sites, executor)
    }

    private companion object {
        const val EXCEPTION_LIVENESS = "exception_liveness"
        const val SLOT_KIND_JOINS = "slot_kind_joins"
        const val SELF_TAIL_CALLS = "self_tail_calls"
        const val LOCAL_CATCHES = "local_catches"
        const val CHUNK_MARKER = "\$c1"
        const val LATE_OVERFLOW = "late_overflow"
        const val LATE_FUNCTION = "late"
        const val LATE_SPLIT = 8
        const val LATE_OVERFLOWING_CHUNK = 2
        const val RECUT_MARKER = "f0\$c4"
        val LATE_ARGUMENTS = listOf(0, 1, 2, 5, 6, 7, 8, 15)
        val LATE_TRAPS = listOf(100, 101, 102, 103, 104)
        const val LOWERING_WORKERS = 2
        val SPLITS = listOf(1, 3)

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
        )
    }
}
