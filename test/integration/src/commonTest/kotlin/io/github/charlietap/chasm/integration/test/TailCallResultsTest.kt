package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.runner
import io.github.charlietap.chasm.runtime.value.NumberValue
import kotlin.test.Test
import kotlin.test.assertEquals

class TailCallResultsTest {

    @Test
    fun `a tail call returns results of different types`() = integrationTest(FIXTURE) {
        val runner = runner()

        listOf("return_call", "return_call_ref").forEach { name ->
            assertEquals(
                ChasmResult.Success(listOf(NumberValue.I32(42), NumberValue.I64(7))),
                runner.invoke(name, listOf(NumberValue.I32(41))),
                "${engine.name()} $name",
            )
        }
    }

    private companion object {
        const val FIXTURE = "tail_call_results"
    }
}
