package io.github.charlietap.chasm.system1

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class WasiResultTest {

    @Test
    fun `expect returns the result of a success`() {

        val success: WasiResult<Int, String> = WasiResult.Success(117)

        assertEquals(117, success.expect("should not fail"))
    }

    @Test
    fun `expect throws with the message and the error`() {

        val error: WasiResult<Int, String> = WasiResult.Error("no folder")

        val failure = assertFailsWith<IllegalStateException> { error.expect("Failed to set up WASI") }

        assertEquals("Failed to set up WASI: no folder", failure.message)
    }
}
