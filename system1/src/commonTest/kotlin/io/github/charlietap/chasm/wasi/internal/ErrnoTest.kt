package io.github.charlietap.chasm.wasi.internal

import kotlin.test.Test
import kotlin.test.assertEquals

class ErrnoTest {

    @Test
    fun `every errno has its position as its code`() {
        assertEquals(List(77) { code -> code }, Errno.entries.map(Errno::code))
    }
}
