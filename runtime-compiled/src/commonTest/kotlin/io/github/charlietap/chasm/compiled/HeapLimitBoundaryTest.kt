@file:OptIn(ExperimentalChasmApi::class)

package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.ExperimentalChasmApi
import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.code.generate
import io.github.charlietap.chasm.compiled.format.ArtifactTarget
import io.github.charlietap.chasm.compiled.internal.platformTarget
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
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

    private val structBytes = when (platformTarget()) {
        ArtifactTarget.HOTSPOT -> HOTSPOT_STRUCT_BYTES
        ArtifactTarget.ART -> ART_STRUCT_BYTES
    }

    private val constantsBytes = structBytes + ARRAY_AND_I31_CONSTANT_BYTES

    @Test
    fun `constant expression allocations count before the first entry`() {

        val below = instantiate(65.bytes)
        val exact = instantiate(66.bytes)

        assertGuestHeapExhausted(invoke(below.instance, "clear"))
        assertSucceeded(invoke(exact.instance, "clear"))
    }

    @Test
    fun `an allocation larger than the limit traps inside the call`() {

        val limited = instantiate(66.bytes)

        assertSucceeded(invoke(limited.instance, "drop-array", listOf(I32(34))))
        assertGuestHeapExhausted(invoke(limited.instance, "drop-array", listOf(I32(35))))
        assertSucceeded(invoke(limited.instance, "clear"))
    }

    @Test
    fun `a struct type larger than the limit traps`() {

        val limited = instantiate(66.bytes)

        assertGuestHeapExhausted(invoke(limited.instance, "drop-wide"))
    }

    @Test
    fun `a call that retains more than the limit fails at its return and recovers once released`() {

        val limited = instantiate(1.MB)

        assertGuestHeapExhausted(retain(limited, RETAINED_COUNT))
        assertSucceeded(invoke(limited.instance, "release"))
        assertSucceeded(retain(limited, RECOVERED_COUNT))
    }

    @Test
    fun `garbage far past the limit never traps`() {

        val limited = instantiate(1.MB)

        repeat(GARBAGE_CALLS) {
            assertSucceeded(invoke(limited.instance, "drop-array", listOf(I32(RETAINED_LENGTH))))
        }
    }

    @Test
    fun `a host callback that reenters the guest is not a boundary`() {

        val limited = instantiate(1.MB)

        val result = invoke(limited.instance, "retain-around-host", listOf(I32(RETAINED_COUNT), I32(RETAINED_LENGTH)))

        assertSucceeded(checkNotNull(reentered))
        assertSucceeded(result)
    }

    @Test
    fun `a call that fails with its own error keeps it when over the limit`() {

        val limited = instantiate(1.MB)

        val result = invoke(limited.instance, "retain-then-trap", listOf(I32(RETAINED_COUNT), I32(RETAINED_LENGTH)))

        assertTrapped(TrapReason.UNREACHABLE, result)
        assertSucceeded(invoke(limited.instance, "release"))
        assertSucceeded(retain(limited, RECOVERED_COUNT))
    }

    @Test
    fun `a result that reaches more than the limit fails the call`() {

        val limited = instantiate(1.MB)

        assertGuestHeapExhausted(invoke(limited.instance, "chain", listOf(I32(RETAINED_COUNT), I32(RETAINED_LENGTH))))
    }

    @Test
    fun `a host allocation after a refused return makes the next call wait for a cleared root`() {

        val limited = instantiate(1.MB)

        assertGuestHeapExhausted(retain(limited, RETAINED_COUNT))
        allocateHostArray(limited)

        assertGuestHeapExhausted(invoke(limited.instance, "release"))
        writeGlobalReference(global(limited.instance, "head"), null)
        assertSucceeded(invoke(limited.instance, "release"))
    }

    @Test
    fun `a module compiled without a limit retains freely`() {

        val unlimited = instantiate(null)

        assertSucceeded(retain(unlimited, RETAINED_COUNT))
    }

    @Test
    fun `a wasm exception that escapes keeps its error when over the limit`() {

        val limited = instantiate(1.MB)

        val result = invoke(limited.instance, "retain-then-throw", listOf(I32(RETAINED_COUNT), I32(RETAINED_LENGTH)))

        val error = assertIs<ChasmResult.Error<*>>(result).error
        val thrown = assertIs<ExecutionError.Thrown>(error)
        assertEquals(checkNotNull(exports(limited.instance).tag("failure")), exceptionTag(thrown.exception))

        assertSucceeded(invoke(limited.instance, "release"))
        assertSucceeded(retain(limited, RECOVERED_COUNT))
    }

    @Test
    fun `a host function that throws leaves the walk due`() {

        val limited = instantiate(1.MB)

        assertFailsWith<IllegalStateException> {
            invoke(limited.instance, "retain-then-fail", listOf(I32(RETAINED_COUNT), I32(RETAINED_LENGTH)))
        }

        assertGuestHeapExhausted(invoke(limited.instance, "release"))
    }

    @Test
    fun `a refused unboxed call clears its reference results`() {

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
    fun `headroom above two gibibytes does not wrap`() {

        val limited = instantiate(4.GB)

        assertSucceeded(invoke(limited.instance, "churn", listOf(I32(CHURN_COUNT), I32(CHURN_LENGTH))))
        assertSucceeded(retain(limited, RECOVERED_COUNT))
    }

    @Test
    fun `a limit below the array header refuses an empty array`() {

        val limited = instantiateFixture(HEAP_LIMIT_DROP_ARRAY, 31.bytes).expect("heap_limit_drop_array instantiates")

        assertGuestHeapExhausted(invoke(limited, "drop-array", listOf(I32(0))))
    }

    @Test
    fun `an initializer larger than the limit fails instantiation`() {

        val result = instantiateFixture(HEAP_LIMIT_INITIALIZER, 512.bytes)

        assertGuestHeapExhausted(result)
    }

    @Test
    fun `a start function that retains too much instantiates and refuses the first call`() {

        val limited = instantiateFixture(HEAP_LIMIT_START, 1.MB).expect("heap_limit_start instantiates")

        assertGuestHeapExhausted(invoke(limited, "release"))
        writeGlobalReference(global(limited, "head"), null)
        assertSucceeded(invoke(limited, "release"))
    }

    @Test
    fun `a graph the host hands back is counted at the next measured call`() {

        val limited = instantiate(1.MB)

        val first = chain(limited)
        val second = chain(limited)
        assertSucceeded(invoke(limited.instance, "adopt", listOf(first)))
        writeGlobalReference(global(limited.instance, "extern"), second.reference)

        assertGuestHeapExhausted(invoke(limited.instance, "drop-array", listOf(I32(MEASURING_ARRAY_LENGTH))))
    }

    @Test
    fun `struct and fixed array and i31 constants count before the first entry`() {

        val below = instantiateFixture(HEAP_LIMIT_CONSTANTS, (constantsBytes - 1).bytes).expect("heap_limit_constants instantiates")
        val exact = instantiateFixture(HEAP_LIMIT_CONSTANTS, constantsBytes.bytes).expect("heap_limit_constants instantiates")

        assertGuestHeapExhausted(invoke(below, "clear"))
        assertSucceeded(invoke(exact, "clear"))
    }

    @Test
    fun `a struct constant larger than the limit fails instantiation`() {

        val below = instantiateFixture(HEAP_LIMIT_STRUCT_CONSTANT, (structBytes - 1).bytes)
        val exact = instantiateFixture(HEAP_LIMIT_STRUCT_CONSTANT, structBytes.bytes)

        assertGuestHeapExhausted(below)
        assertIs<ChasmResult.Success<*>>(exact)
    }

    private fun instantiate(gcHeap: Bytes?): LimitedInstance {

        val module = generate(fixture(HEAP_LIMIT), JvmOptions(runtime = config(gcHeap))).compiledModule()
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

        val module = generate(fixture(name), JvmOptions(runtime = config(gcHeap))).compiledModule()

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
        const val HOTSPOT_STRUCT_BYTES = 24
        const val ART_STRUCT_BYTES = 16
        const val ARRAY_AND_I31_CONSTANT_BYTES = 90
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
