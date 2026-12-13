package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.embedding.value.NumberValue.I64
import io.github.charlietap.chasm.embedding.value.ReferenceValue
import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals

class MultiReferencesTest {

    @Test
    fun severalResultsCarryReferencesThroughCalls() {

        val instance = instantiate()
        val first = ReferenceValue.Extern("first")
        val second = ReferenceValue.Extern("second")

        val result = function(instance, "swap")(listOf(first, second)).expect("swap")

        assertEquals(listOf(second, first, I32(7)), result)
    }

    @Test
    fun severalResultsCarryReferencesThroughTailCalls() {

        val instance = instantiate()
        val first = ReferenceValue.Extern("first")
        val second = ReferenceValue.Extern("second")

        val result = function(instance, "tail_swap")(listOf(first, second)).expect("tail_swap")

        assertEquals(listOf(second, first, I32(7)), result)
    }

    @Test
    fun argumentArraysCarryReferences() {

        val instance = instantiate()
        val value = ReferenceValue.Extern("wide")

        val result = function(instance, "wide")(listOf(value)).expect("wide")

        assertEquals(listOf(value, I64(WIDE_SUM)), result)
    }

    private fun instantiate(): Instance {

        val module = dexModule("multi_references")
        val store = store(module)

        return runBlocking { instance(store, module, emptyList()) }.expect("instance")
    }

    private companion object {
        const val WIDE_SUM = 5050L
    }
}
