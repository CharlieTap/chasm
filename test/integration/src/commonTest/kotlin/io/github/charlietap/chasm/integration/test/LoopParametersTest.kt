package io.github.charlietap.chasm.integration.test

import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.integration.integrationTest
import io.github.charlietap.chasm.integration.runner
import io.github.charlietap.chasm.runtime.value.NumberValue
import kotlin.test.Test
import kotlin.test.assertEquals

class LoopParametersTest {

    @Test
    fun `a loop replaces parameters that did not start in consecutive slots`() = integrationTest(FIXTURE) {
        val runner = runner()

        assertEquals(result(55), runner.invoke("fibonacci", listOf(NumberValue.I32(10))), engine.name())
        assertEquals(result(5 - 7), runner.invoke("swap", listOf(NumberValue.I32(1), NumberValue.I32(7), NumberValue.I32(5))), engine.name())
        assertEquals(result(7 - 5), runner.invoke("swap", listOf(NumberValue.I32(2), NumberValue.I32(7), NumberValue.I32(5))), engine.name())
    }

    private fun result(value: Int) = ChasmResult.Success(listOf(NumberValue.I32(value)))

    private companion object {
        const val FIXTURE = "loop_parameters"
    }
}
