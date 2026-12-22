package io.github.charlietap.chasm.wasi.internal

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse

class CompletionTest {

    @Test
    fun `every errno survives a completion`() {

        val failures = Errno.entries - Errno.SUCCESS

        assertEquals(failures, failures.map { errno -> Completion(errno).errno })
        assertEquals(failures, failures.filter { errno -> Completion(errno).failed })
    }

    @Test
    fun `a count is a success`() {
        assertFalse(Completion(0).failed)
        assertFalse(Completion(Long.MAX_VALUE).failed)
        assertEquals(Errno.SUCCESS, Completion(0).errno)
    }
}
