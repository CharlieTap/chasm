package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.compiled.code.CompiledFixture
import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MB
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.error.InvocationError
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Function
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import java.lang.ref.WeakReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

class FunctionRetentionTest {

    private val fixture = CompiledFixture(fixture(FUNCTION_RETENTION))

    private val config = RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = 1.MB)))

    private val limited = CompiledFixture(fixture(FUNCTION_RETENTION), JvmOptions(runtime = config))

    @Test
    fun `a reference result is collected once the caller takes and drops it`() {

        val function = function(fixture.instance, "pair")
        val pair = function.unboxed()

        val payload = payloadOfForgottenCall { payload ->
            pair.writeReference(0, payload)
            pair().expect("pair")
            assertSame(payload, pair.takeReference(0))
        }
        awaitCollected(payload)

        assertNull(payload.get(), "the function still reaches the reference it returned")
        assertNull(pair.takeReference(0))
        assertEquals(PAIR_TAG, returnedTag(function))
    }

    @Test
    fun `a reference returned between guest functions is collected after the call`() {

        val function = function(fixture.instance, "call_pair")
        val callPair = function.unboxed()

        val payload = payloadOfForgottenCall { payload ->
            callPair.writeReference(0, payload)
            callPair().expect("call_pair")
        }
        awaitCollected(payload)

        assertNull(payload.get(), "the function still reaches a reference returned inside the call")
        assertNull(callPair.takeReference(0))
        assertEquals(PAIR_TAG, returnedTag(function))
    }

    @Test
    fun `a reference result is collected under gcHeap once the caller takes and drops it`() {

        val function = function(limited.instance, "pair")
        val pair = function.unboxed()

        val payload = payloadOfForgottenCall { payload ->
            pair.writeReference(0, payload)
            pair().expect("pair")
            assertSame(payload, pair.takeReference(0))
        }
        awaitCollected(payload)

        assertNull(payload.get(), "the function still reaches the reference it returned")
        assertNull(pair.takeReference(0))
        assertEquals(PAIR_TAG, returnedTag(function))
    }

    @Test
    fun `a reference returned in a list is collected once the caller drops it`() {

        val pair = function(fixture.instance, "pair")

        val payload = payloadOfForgottenCall { payload -> pair(listOf(ReferenceValue.Extern(payload))).expect("pair") }
        awaitCollected(payload)

        assertNull(payload.get(), "the function still reaches the reference it returned")
        assertEquals(NumberValue.I32(PAIR_TAG), pair(listOf(ReferenceValue.Extern("text"))).expect("pair").last())
    }

    @Test
    fun `a reference result nobody takes is collected after the next call traps`() {

        val trapOrReturn = function(fixture.instance, "trap_or_return").unboxed()

        val payload = payloadOfForgottenCall { payload ->
            trapOrReturn.writeReference(1, payload)
            trapOrReturn().expect("trap_or_return")
        }
        trapOrReturn.writeI32(0, 1)
        assertIs<ChasmResult.Error<InvocationError>>(trapOrReturn())
        awaitCollected(payload)

        assertNull(payload.get(), "the call still reaches the result of the call before")
        assertNull(trapOrReturn.takeReference(0))
    }

    @Test
    fun `a reference argument is collected after a trap`() {

        val trapWith = function(fixture.instance, "trap_with").unboxed()

        val payload = payloadOfForgottenCall { payload ->
            trapWith.writeReference(0, payload)
            assertIs<ChasmResult.Error<InvocationError>>(trapWith())
        }
        awaitCollected(payload)

        assertNull(payload.get(), "the call still reaches its argument after a trap")
        assertNull(trapWith.takeReference(0))
    }

    @Test
    fun `a reference argument is collected after another argument is refused`() {

        val requireSecond = function(fixture.instance, "require_second").unboxed()

        val payload = payloadOfForgottenCall { payload ->
            requireSecond.writeReference(0, payload)
            assertFailsWith<IllegalArgumentException> { requireSecond() }
        }
        awaitCollected(payload)

        assertNull(payload.get(), "the call still reaches its argument after a refusal")
        assertNull(requireSecond.takeReference(0))
    }

    private fun payloadOfForgottenCall(call: (Any) -> Unit): WeakReference<Any> {

        val payload = Any()

        call(payload)

        return WeakReference(payload)
    }

    private fun returnedTag(function: Function): Int {

        val call = function.unboxed()
        call.writeReference(0, Any())

        call().expect("the call succeeds")

        return call.readI32(function.type.results.types.lastIndex)
    }

    private fun awaitCollected(reference: WeakReference<*>) {

        var attempts = 0
        while (reference.get() != null && attempts < COLLECTION_ATTEMPTS) {
            System.gc()
            Thread.sleep(COLLECTION_PAUSE_MILLIS)
            attempts++
        }
    }

    private companion object {
        const val FUNCTION_RETENTION = "function_retention"
        const val PAIR_TAG = 7
        const val COLLECTION_ATTEMPTS = 20
        const val COLLECTION_PAUSE_MILLIS = 50L
    }
}
