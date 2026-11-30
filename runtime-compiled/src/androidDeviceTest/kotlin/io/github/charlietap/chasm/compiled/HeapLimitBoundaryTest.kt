@file:OptIn(ExperimentalChasmApi::class)

package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.ExperimentalChasmApi
import io.github.charlietap.chasm.config.Bytes
import io.github.charlietap.chasm.config.GB
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MB
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.config.bytes
import io.github.charlietap.chasm.embedding.dsl.FunctionTypeBuilder
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.error.InstantiationError
import io.github.charlietap.chasm.embedding.error.TrapReason
import io.github.charlietap.chasm.embedding.exports
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.global.readGlobalReference
import io.github.charlietap.chasm.embedding.global.writeGlobalReference
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.invoke
import io.github.charlietap.chasm.embedding.invokeUnboxed
import io.github.charlietap.chasm.embedding.prepareFunction
import io.github.charlietap.chasm.embedding.reference.allocateNumericArray
import io.github.charlietap.chasm.embedding.reference.arrayType
import io.github.charlietap.chasm.embedding.reference.exceptionTag
import io.github.charlietap.chasm.embedding.reference.readStructReference
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Global
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.reference.ArrayReference
import io.github.charlietap.chasm.reference.StructReference
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class HeapLimitBoundaryTest {

    private var reentered: ChasmResult<List<ExecutionValue>, *>? = null

    @Test
    fun constant_expression_allocations_count_before_the_first_entry() {

        val below = instantiate(65.bytes)
        val exact = instantiate(66.bytes)

        assertGuestHeapExhausted(invoke(below.instance, "clear"))
        assertSucceeded(invoke(exact.instance, "clear"))
    }

    @Test
    fun an_allocation_larger_than_the_limit_traps_inside_the_call() {

        val limited = instantiate(66.bytes)

        assertSucceeded(invoke(limited.instance, "drop-array", listOf(I32(34))))
        assertGuestHeapExhausted(invoke(limited.instance, "drop-array", listOf(I32(35))))
        assertSucceeded(invoke(limited.instance, "clear"))
    }

    @Test
    fun a_struct_type_larger_than_the_limit_traps() {

        val limited = instantiate(66.bytes)

        assertGuestHeapExhausted(invoke(limited.instance, "drop-wide"))
    }

    @Test
    fun a_call_that_retains_more_than_the_limit_fails_at_its_return_and_recovers_once_released() {

        val limited = instantiate(1.MB)

        assertGuestHeapExhausted(retain(limited, RETAINED_COUNT))
        assertSucceeded(invoke(limited.instance, "release"))
        assertSucceeded(retain(limited, RECOVERED_COUNT))
    }

    @Test
    fun garbage_far_past_the_limit_never_traps() {

        val limited = instantiate(1.MB)

        repeat(GARBAGE_CALLS) {
            assertSucceeded(invoke(limited.instance, "drop-array", listOf(I32(RETAINED_LENGTH))))
        }
    }

    @Test
    fun a_host_callback_that_reenters_the_guest_is_not_a_boundary() {

        val limited = instantiate(1.MB)

        val result = invoke(limited.instance, "retain-around-host", listOf(I32(RETAINED_COUNT), I32(RETAINED_LENGTH)))

        assertSucceeded(checkNotNull(reentered))
        assertSucceeded(result)
    }

    @Test
    fun a_call_that_fails_with_its_own_error_keeps_it_when_over_the_limit() {

        val limited = instantiate(1.MB)

        val result = invoke(limited.instance, "retain-then-trap", listOf(I32(RETAINED_COUNT), I32(RETAINED_LENGTH)))

        assertTrapped(TrapReason.UNREACHABLE, result)
        assertSucceeded(invoke(limited.instance, "release"))
        assertSucceeded(retain(limited, RECOVERED_COUNT))
    }

    @Test
    fun a_result_that_reaches_more_than_the_limit_fails_the_call() {

        val limited = instantiate(1.MB)

        assertGuestHeapExhausted(invoke(limited.instance, "chain", listOf(I32(RETAINED_COUNT), I32(RETAINED_LENGTH))))
    }

    @Test
    fun a_host_allocation_after_a_refused_return_makes_the_next_call_wait_for_a_cleared_root() {

        val limited = instantiate(1.MB)

        assertGuestHeapExhausted(retain(limited, RETAINED_COUNT))
        allocateHostArray(limited)

        assertGuestHeapExhausted(invoke(limited.instance, "release"))
        writeGlobalReference(global(limited.instance, "head"), null)
        assertSucceeded(invoke(limited.instance, "release"))
    }

    @Test
    fun a_module_compiled_without_a_limit_retains_freely() {

        val unlimited = instantiate(null)

        assertSucceeded(retain(unlimited, RETAINED_COUNT))
    }

    @Test
    fun a_wasm_exception_that_escapes_keeps_its_error_when_over_the_limit() {

        val limited = instantiate(1.MB)

        val result = invoke(limited.instance, "retain-then-throw", listOf(I32(RETAINED_COUNT), I32(RETAINED_LENGTH)))

        val error = assertIs<ChasmResult.Error<*>>(result).error
        val thrown = assertIs<ExecutionError.Thrown>(error)
        assertEquals(checkNotNull(exports(limited.instance).tag("failure")), exceptionTag(thrown.exception))

        assertSucceeded(invoke(limited.instance, "release"))
        assertSucceeded(retain(limited, RECOVERED_COUNT))
    }

    @Test
    fun a_host_function_that_throws_leaves_the_walk_due() {

        val limited = instantiate(1.MB)

        assertFailsWith<IllegalStateException> {
            invoke(limited.instance, "retain-then-fail", listOf(I32(RETAINED_COUNT), I32(RETAINED_LENGTH)))
        }

        assertGuestHeapExhausted(invoke(limited.instance, "release"))
    }

    @Test
    fun a_refused_unboxed_call_clears_its_reference_results() {

        val limited = instantiate(1.MB)
        val pair = prepareFunction(limited.instance, "pair").expect("pair is exported")
        val words = longArrayOf(RETAINED_COUNT.toLong(), RETAINED_LENGTH.toLong())
        val references = arrayOfNulls<Any>(2)

        val result = pair.invokeUnboxed(words, references)

        assertGuestHeapExhausted(result)
        assertNull(references[0])
        assertNull(references[1])
        assertSucceeded(invoke(limited.instance, "release"))
    }

    @Test
    fun headroom_above_two_gibibytes_does_not_wrap() {

        val limited = instantiate(4.GB)

        assertSucceeded(invoke(limited.instance, "churn", listOf(I32(CHURN_COUNT), I32(CHURN_LENGTH))))
        assertSucceeded(retain(limited, RECOVERED_COUNT))
    }

    @Test
    fun a_limit_below_the_array_header_refuses_an_empty_array() {

        val limited = instantiateFixture(HEAP_LIMIT_DROP_ARRAY, 31.bytes).expect("heap_limit_drop_array instantiates")

        assertGuestHeapExhausted(invoke(limited, "drop-array", listOf(I32(0))))
    }

    @Test
    fun an_initializer_larger_than_the_limit_fails_instantiation() {

        val result = instantiateFixture(HEAP_LIMIT_INITIALIZER, 512.bytes)

        assertGuestHeapExhausted(result)
    }

    @Test
    fun a_start_function_that_retains_too_much_instantiates_and_refuses_the_first_call() {

        val limited = instantiateFixture(HEAP_LIMIT_START, 1.MB).expect("heap_limit_start instantiates")

        assertGuestHeapExhausted(invoke(limited, "release"))
        writeGlobalReference(global(limited, "head"), null)
        assertSucceeded(invoke(limited, "release"))
    }

    @Test
    fun a_graph_the_host_hands_back_is_counted_at_the_next_measured_call() {

        val limited = instantiate(1.MB)

        val first = chain(limited)
        val second = chain(limited)
        assertSucceeded(invoke(limited.instance, "adopt", listOf(first)))
        writeGlobalReference(global(limited.instance, "extern"), second.reference)

        assertGuestHeapExhausted(invoke(limited.instance, "drop-array", listOf(I32(MEASURING_ARRAY_LENGTH))))
    }

    @Test
    fun struct_fixed_array_and_i31_constants_count_before_the_first_entry() {

        val below = instantiateFixture(HEAP_LIMIT_CONSTANTS, (CONSTANTS_BYTES - 1).bytes).expect("heap_limit_constants instantiates")
        val exact = instantiateFixture(HEAP_LIMIT_CONSTANTS, CONSTANTS_BYTES.bytes).expect("heap_limit_constants instantiates")

        assertGuestHeapExhausted(invoke(below, "clear"))
        assertSucceeded(invoke(exact, "clear"))
    }

    @Test
    fun a_struct_constant_larger_than_the_limit_fails_instantiation() {

        val below = instantiateFixture(HEAP_LIMIT_STRUCT_CONSTANT, (STRUCT_BYTES - 1).bytes)
        val exact = instantiateFixture(HEAP_LIMIT_STRUCT_CONSTANT, STRUCT_BYTES.bytes)

        assertGuestHeapExhausted(below)
        assertIs<ChasmResult.Success<*>>(exact)
    }

    private fun instantiate(gcHeap: Bytes?): LimitedInstance {

        val module = dexModule(HEAP_LIMIT, config(gcHeap))
        val store = store(module)

        lateinit var created: Instance
        val reenter = function(
            store,
            FunctionTypeBuilder().build(),
            HostFunction { _, _ ->
                reentered = invoke(created, "drop-array", listOf(I32(1)))
            },
        )
        val fail = function(
            store,
            FunctionTypeBuilder().build(),
            HostFunction { _, _ ->
                throw IllegalStateException("the host fails")
            },
        )
        val imports = listOf(Import("host", "reenter", reenter), Import("host", "fail", fail))
        created = runBlocking { instance(store, module, imports) }.expect("heap_limit instantiates")

        return LimitedInstance(store, created)
    }

    private fun instantiateFixture(
        name: String,
        gcHeap: Bytes,
    ): ChasmResult<Instance, InstantiationError> {

        val module = dexModule(name, config(gcHeap))

        return runBlocking { instance(store(module), module, emptyList()) }
    }

    private fun config(gcHeap: Bytes?): RuntimeConfig {
        return RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = gcHeap)))
    }

    private fun retain(
        limited: LimitedInstance,
        count: Int,
    ): ChasmResult<List<ExecutionValue>, *> {
        return invoke(limited.instance, "retain", listOf(I32(count), I32(RETAINED_LENGTH)))
    }

    private fun chain(limited: LimitedInstance): ReferenceValue.Struct {

        val result = invoke(limited.instance, "chain", listOf(I32(HANDED_BACK_COUNT), I32(RETAINED_LENGTH)))

        return assertIs<ReferenceValue.Struct>(result.expect("chain succeeds").single())
    }

    private fun allocateHostArray(limited: LimitedInstance) {

        val head = assertIs<StructReference>(readGlobalReference(global(limited.instance, "head")))
        val bytes = assertIs<ArrayReference>(readStructReference(head, 1))

        allocateNumericArray(limited.store, arrayType(bytes), HOST_ALLOCATION_LENGTH, 0L)
    }

    private fun global(
        instance: Instance,
        name: String,
    ): Global {
        return checkNotNull(exports(instance).global(name))
    }

    private fun assertSucceeded(result: ChasmResult<List<ExecutionValue>, *>) {
        assertEquals(ChasmResult.Success(emptyList()), result)
    }

    private fun assertGuestHeapExhausted(result: ChasmResult<*, *>) {
        assertTrapped(TrapReason.GUEST_HEAP_EXHAUSTED, result)
    }

    private fun assertTrapped(
        reason: TrapReason,
        result: ChasmResult<*, *>,
    ) {

        val error = assertIs<ChasmResult.Error<*>>(result).error
        val trapped = assertIs<ExecutionError.Trapped>(error)

        assertEquals(reason, trapped.trap.reason)
    }

    private class LimitedInstance(
        val store: Store,
        val instance: Instance,
    )

    private companion object {
        const val HEAP_LIMIT = "heap_limit"
        const val HEAP_LIMIT_INITIALIZER = "heap_limit_initializer"
        const val HEAP_LIMIT_START = "heap_limit_start"
        const val HEAP_LIMIT_DROP_ARRAY = "heap_limit_drop_array"
        const val HEAP_LIMIT_CONSTANTS = "heap_limit_constants"
        const val HEAP_LIMIT_STRUCT_CONSTANT = "heap_limit_struct_constant"
        const val CONSTANTS_BYTES = 106
        const val STRUCT_BYTES = 16
        const val RETAINED_COUNT = 512
        const val RECOVERED_COUNT = 8
        const val RETAINED_LENGTH = 4096
        const val GARBAGE_CALLS = 4096
        const val HANDED_BACK_COUNT = 200
        const val MEASURING_ARRAY_LENGTH = 262144
        const val HOST_ALLOCATION_LENGTH = 16
        const val CHURN_COUNT = 3072
        const val CHURN_LENGTH = 1048576
    }
}
