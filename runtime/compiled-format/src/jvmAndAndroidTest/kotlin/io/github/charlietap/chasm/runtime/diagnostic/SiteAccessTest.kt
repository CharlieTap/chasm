package io.github.charlietap.chasm.runtime.diagnostic

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

class SiteAccessTest {

    @Test
    fun `memory, kind, width and addend round trip`() {

        for (memory in listOf(0, 70_000)) {
            for (width in listOf(1, 2, 4, 8, 16)) {
                for (isWrite in listOf(false, true)) {
                    for (addend in listOf(0L, (1L shl 33) - 1)) {

                        val access = SiteAccess(memory, isWrite, width, addend)

                        assertEquals(memory, access.memory)
                        assertEquals(isWrite, access.isWrite)
                        assertEquals(width, access.width)
                        assertEquals(addend, access.addend)
                    }
                }
            }
        }
    }

    @Test
    fun `a width that is not a power of two is refused`() {

        assertFailsWith<IllegalArgumentException> { SiteAccess(memory = 0, isWrite = false, width = 3, addend = 0) }
    }

    @Test
    fun `an addend of two to the thirty third is refused`() {

        assertFailsWith<IllegalArgumentException> { SiteAccess(memory = 0, isWrite = false, width = 4, addend = 1L shl 33) }
    }
}
