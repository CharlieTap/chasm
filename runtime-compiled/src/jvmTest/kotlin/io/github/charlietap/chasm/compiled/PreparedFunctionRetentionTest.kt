@file:OptIn(ExperimentalChasmApi::class)

package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.ExperimentalChasmApi
import io.github.charlietap.chasm.compiled.code.CompiledFixture
import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.config.Limits
import io.github.charlietap.chasm.config.MB
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.invokeUnboxed
import io.github.charlietap.chasm.embedding.prepareFunction
import io.github.charlietap.chasm.embedding.shapes.PreparedFunction
import io.github.charlietap.chasm.embedding.shapes.expect
import java.lang.ref.WeakReference
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class PreparedFunctionRetentionTest {

    private val fixture = CompiledFixture(fixture(PREPARED_FUNCTION_RETENTION))

    private val config = RuntimeConfig(limits = Limits(memory = MemoryLimits(gcHeap = 1.MB)))

    private val limited = CompiledFixture(fixture(PREPARED_FUNCTION_RETENTION), JvmOptions(runtime = config))

    @Test
    fun `a reference result is collected once the caller drops it`() {

        val pair = prepare("pair")

        val payload = payloadOfForgottenCall(pair)
        awaitCollected(payload)

        assertNull(payload.get(), "the prepared function still reaches the reference it returned")
        assertEquals(PAIR_TAG, returnedTag(pair))
    }

    @Test
    fun `a reference returned between guest functions is collected after the call`() {

        val callPair = prepare("call_pair")

        val payload = payloadOfForgottenCall(callPair)
        awaitCollected(payload)

        assertNull(payload.get(), "the prepared function still reaches a reference returned inside the call")
        assertEquals(PAIR_TAG, returnedTag(callPair))
    }

    @Test
    fun `a reference result is collected under gcHeap once the caller drops it`() {

        val pair = prepareFunction(limited.instance, "pair").expect("pair is exported")

        val payload = payloadOfForgottenCall(pair)
        awaitCollected(payload)

        assertNull(payload.get(), "the prepared function still reaches the reference it returned")
        assertEquals(PAIR_TAG, returnedTag(pair))
    }

    private fun prepare(name: String): PreparedFunction {
        return prepareFunction(fixture.instance, name).expect("$name is exported")
    }

    private fun payloadOfForgottenCall(function: PreparedFunction): WeakReference<Any> {

        val payload = Any()
        val words = LongArray(function.slots)
        val references = arrayOfNulls<Any>(function.slots)
        references[0] = payload

        function.invokeUnboxed(words, references).expect("the call succeeds")

        return WeakReference(payload)
    }

    private fun returnedTag(function: PreparedFunction): Int {

        val words = LongArray(function.slots)
        val references = arrayOfNulls<Any>(function.slots)
        references[0] = Any()

        function.invokeUnboxed(words, references).expect("the call succeeds")

        return words[function.type.results.types.lastIndex].toInt()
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
        const val PREPARED_FUNCTION_RETENTION = "prepared_function_retention"
        const val PAIR_TAG = 7
        const val COLLECTION_ATTEMPTS = 20
        const val COLLECTION_PAUSE_MILLIS = 50L
    }
}
