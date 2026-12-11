package io.github.charlietap.chasm.compiled

import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.compiler.backend.dex.DexOptions
import io.github.charlietap.chasm.compiler.backend.dex.abi.ART_BYTE_ARRAY_BASE_OFFSET
import io.github.charlietap.chasm.compiler.driver.SourceLocations
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.embedding.dsl.FunctionTypeBuilder
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.error.WasmFrame
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.parallel.coroutines.CallerParticipatingParallelTaskExecutor
import io.github.charlietap.chasm.validator.WasmModuleValidator
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotEquals
import kotlin.test.assertSame
import kotlin.test.assertTrue
import io.github.charlietap.chasm.embedding.module as interpretedModule
import io.github.charlietap.chasm.embedding.store as interpreterStore

class GeneratedFaultTest {

    private val hostNull = NullPointerException("host null")
    private val hostBounds = ArrayIndexOutOfBoundsException("host bounds")

    @Test
    fun a_null_receiver_traps_with_a_null_reference() {

        val instance = compiled(RuntimeConfig())

        assertTrap(TrapReason.NULL_REFERENCE, invoke(instance, "null_read", emptyList()))
        assertTrap(TrapReason.NULL_REFERENCE, invoke(instance, "late_null_read", listOf(I32(2))))
    }

    @Test
    fun an_index_outside_the_array_traps_with_array_out_of_bounds() {

        val instance = compiled(RuntimeConfig())

        OUT_OF_BOUNDS.forEach { index ->
            assertTrap(TrapReason.ARRAY_OUT_OF_BOUNDS, invoke(instance, "bounds_read", listOf(I32(index))))
            assertTrap(TrapReason.ARRAY_OUT_OF_BOUNDS, invoke(instance, "bounds_write", listOf(I32(index))))
            assertTrap(TrapReason.ARRAY_OUT_OF_BOUNDS, invoke(instance, "late_bounds_read", listOf(I32(index))))
        }
        assertEquals(listOf(I32(0)), invoke(instance, "bounds_read", listOf(I32(3))).expect("bounds_read"))
    }

    @Test
    fun a_fault_inside_a_try_table_is_not_caught_by_catch_all() {

        val instance = compiled(RuntimeConfig())

        assertTrap(TrapReason.NULL_REFERENCE, invoke(instance, "null_in_handler_region", emptyList()))
    }

    @Test
    fun faults_in_the_chunks_of_a_split_function_trap_like_the_whole_function() {

        SPLITS.forEach { split ->
            val className = dexClassName()
            val lowered = lower(resourceBytes("modules/$FIXTURE.wasm"), className, split)
            val module = module(DexInput.memory(lowered.dex, lowered.resources), className).expect("loads")
            val store = store(module)
            val instance = runBlocking { instance(store, module, imports(store)) }.expect("instantiates")

            assertTrue(lowered.dex.any { dex -> CHUNK_MARKER in String(dex, Charsets.ISO_8859_1) }, "split $split")
            assertTrap(TrapReason.NULL_REFERENCE, invoke(instance, "late_null_read", listOf(I32(2))))
            assertTrap(TrapReason.ARRAY_OUT_OF_BOUNDS, invoke(instance, "late_bounds_read", listOf(I32(4))))
            assertTrap(TrapReason.ARRAY_OUT_OF_BOUNDS, invoke(instance, "late_bounds_read", listOf(I32(-1))))
            assertEquals(listOf(I32(9)), invoke(instance, "late_bounds_read", listOf(I32(2))).expect("late_bounds_read"))
        }
    }

    @Test
    fun repeated_faults_in_one_store_keep_trapping_at_the_same_site() {

        val instance = compiled(RUNTIME_WITH_STACKTRACES)
        val firstNull = topFrame(invoke(instance, "null_read", emptyList()))
        val firstBounds = topFrame(invoke(instance, "bounds_read", listOf(I32(4))))

        repeat(REPEATS) {
            assertSameFrame(firstNull, topFrame(invoke(instance, "null_read", emptyList())))
            assertSameFrame(firstBounds, topFrame(invoke(instance, "bounds_read", listOf(I32(4)))))
        }
        assertEquals(listOf(I32(0)), invoke(instance, "bounds_read", listOf(I32(0))).expect("bounds_read"))
    }

    @Test
    fun repeated_faults_without_stacktraces_keep_their_trap_reasons() {

        val instance = compiled(RuntimeConfig())

        repeat(REPEATS) {
            assertTrap(TrapReason.NULL_REFERENCE, invoke(instance, "null_read", emptyList()))
            assertTrap(TrapReason.ARRAY_OUT_OF_BOUNDS, invoke(instance, "bounds_read", listOf(I32(4))))
        }
    }

    @Test
    fun a_traced_fault_names_the_site_the_interpreter_names() {

        val compiled = compiled(RUNTIME_WITH_STACKTRACES)
        val interpreted = interpreted()

        FAULTING_CALLS.forEach { (name, arguments) ->
            assertSameFrame(topFrame(invoke(interpreted, name, arguments)), topFrame(invoke(compiled, name, arguments)))
        }
    }

    @Test
    fun host_functions_that_throw_null_pointer_or_index_exceptions_are_not_turned_into_traps() {

        listOf(RuntimeConfig(), RUNTIME_WITH_STACKTRACES).forEach { config ->
            val instance = compiled(config)

            assertHostFailure(hostNull, TrapReason.NULL_REFERENCE) { invoke(instance, "call_host_null", emptyList()) }
            assertHostFailure(hostBounds, TrapReason.ARRAY_OUT_OF_BOUNDS) { invoke(instance, "call_host_bounds", emptyList()) }
            assertEquals(listOf(I32(0)), invoke(instance, "bounds_read", listOf(I32(1))).expect("bounds_read"))
        }
    }

    private fun compiled(config: RuntimeConfig): Instance {

        val module = dexModule(FIXTURE, config)
        val store = store(module)

        return instantiate(store, module)
    }

    private fun interpreted(): Instance {

        val module = runBlocking { interpretedModule(resourceBytes("modules/$FIXTURE.wasm")) }.expect("decodes")
        val store = interpreterStore(RUNTIME_WITH_STACKTRACES)

        return instantiate(store, module)
    }

    private fun instantiate(
        store: Store,
        module: Module,
    ): Instance {
        return runBlocking { instance(store, module, imports(store)) }.expect("instantiates")
    }

    private fun imports(store: Store): List<Import> {

        val empty = FunctionTypeBuilder().build()

        return listOf(
            Import("env", "host_null", function(store, empty, HostFunction { _, _ -> throw hostNull })),
            Import("env", "host_bounds", function(store, empty, HostFunction { _, _ -> throw hostBounds })),
        )
    }

    private fun assertTrap(
        reason: TrapReason,
        result: ChasmResult<*, *>,
    ) {
        val error = assertIs<ChasmResult.Error<*>>(result).error
        assertEquals(reason, assertIs<ExecutionError.Trapped>(error).trap.reason, error.toString())
    }

    private fun topFrame(result: ChasmResult<*, *>): WasmFrame {

        val error = assertIs<ChasmResult.Error<*>>(result).error
        val frames = checkNotNull(assertIs<ExecutionError.Trapped>(error).trap.stackTrace) { error.toString() }.frames

        return frames.first()
    }

    private fun assertSameFrame(
        expected: WasmFrame,
        actual: WasmFrame,
    ) {
        assertEquals(expected.functionIndex, actual.functionIndex, "$expected / $actual")
        assertEquals(expected.wasmOffset, actual.wasmOffset, "$expected / $actual")
    }

    private fun assertHostFailure(
        thrown: RuntimeException,
        mapped: TrapReason,
        call: () -> ChasmResult<*, *>,
    ) {

        val result = runCatching { call() }
        val failure = result.exceptionOrNull()

        if (failure != null) {
            assertSame(thrown, failure)
        } else {
            val error = assertIs<ChasmResult.Error<*>>(result.getOrThrow()).error
            assertNotEquals(mapped, (error as? ExecutionError.Trapped)?.trap?.reason, error.toString())
        }
    }

    private fun lower(
        bytes: ByteArray,
        className: String,
        split: Int,
    ): LoweredDex {

        val config = ModuleConfig()
        val decoded = WasmModuleDecoder(config, bytes).getOrElse { failure -> error("$failure") }
        val module = WasmModuleValidator(config, decoded).getOrElse { failure -> error("$failure") }
        val code = ModuleCompiler(module, module.typeResolver(), recordProvenance = false, devirtualiseIndirectCalls = false)
            .getOrElse { failure -> error("$failure") }
        val executor = CallerParticipatingParallelTaskExecutor(Dispatchers.Default, LOWERING_WORKERS)
        val options = DexOptions(
            entryClass = className,
            runtime = RuntimeConfig(),
            byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET,
            splitInstructions = split,
        )

        return lowerDex(module, code, options, SourceLocations.Unrecorded, executor)
    }

    private companion object {
        const val FIXTURE = "generated_faults"
        const val CHUNK_MARKER = "\$c1"
        const val LOWERING_WORKERS = 2
        const val REPEATS = 20_000
        val SPLITS = listOf(1, 3)
        val OUT_OF_BOUNDS = listOf(-1, 4, Int.MIN_VALUE, Int.MAX_VALUE)
        val RUNTIME_WITH_STACKTRACES = RuntimeConfig(stacktraces = true)
        val FAULTING_CALLS: List<Pair<String, List<ExecutionValue>>> = listOf(
            "null_read" to emptyList(),
            "late_null_read" to listOf(I32(2)),
            "bounds_read" to listOf(I32(4)),
            "bounds_write" to listOf(I32(-1)),
            "late_bounds_read" to listOf(I32(4)),
            "null_in_handler_region" to emptyList(),
        )
    }
}
