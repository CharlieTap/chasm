package io.github.charlietap.chasm.compiled.code

import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import kotlin.test.Test
import kotlin.test.assertEquals

class EntriesTest {

    @Test
    fun `functions of a called type share entry classes of at most 24 and are each called through them`() {
        val fixture = CompiledFixture(fixture("entries"))

        assertEquals(CALLED_TYPE_CLASSES + RESIDUAL_CLASSES, fixture.generated.classes.keys.count { name -> name.substringAfterLast('$').startsWith("Entries") })
        assertEquals(listOf(I32(2_080)), fixture.call("loop", I32(64), I32(63)))
        assertEquals(listOf(I32(42)), fixture.call("inc", I32(41)))
    }

    private companion object {
        const val CALLED_TYPE_CLASSES = 3
        const val RESIDUAL_CLASSES = 1
    }
}
