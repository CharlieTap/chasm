package io.github.charlietap.chasm.compiled.code

import io.github.charlietap.chasm.compiler.backend.jvm.JvmOptions
import io.github.charlietap.chasm.compiler.backend.jvm.MemoryLowering
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import kotlin.test.Test
import kotlin.test.assertEquals

class MemoryRefreshTest {

    @Test
    fun `memory grown before a locally caught throw is read in the handler`() {
        val fixture = CompiledFixture(fixture(FIXTURE), options = JvmOptions(memory = MemoryLowering.BYTE_BUFFER))

        assertEquals(listOf(I32(CAUGHT_VALUE)), fixture.call("caught_after_grow"))
    }

    @Test
    fun `memory grown before a self tail call is read after the restart`() {
        val fixture = CompiledFixture(fixture(FIXTURE), options = JvmOptions(memory = MemoryLowering.BYTE_BUFFER))

        assertEquals(listOf(I32(RESTARTED_VALUE)), fixture.call("restart_after_grow", I32(1)))
    }

    private companion object {
        const val FIXTURE = "refresh_edges"
        const val CAUGHT_VALUE = 7
        const val RESTARTED_VALUE = 9
    }
}
