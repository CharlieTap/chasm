package io.github.charlietap.chasm.wasi.internal

import kotlin.test.Test
import kotlin.test.assertEquals

class IoVectorLayoutTest {

    @Test
    fun `an io vector is a pointer and a length`() {
        assertEquals(8, IoVectorLayout.SIZE)
        assertEquals(listOf(0, 4), listOf(IoVectorLayout.BUFFER_POINTER, IoVectorLayout.BUFFER_LENGTH))
    }
}
