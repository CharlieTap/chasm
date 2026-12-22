package io.github.charlietap.chasm.wasi.internal.descriptor

import kotlin.test.Test
import kotlin.test.assertEquals

class WindowsNamesTest {

    @Test
    fun `names that Windows reads as something else are refused`() {

        val refused = listOf("C:", "C:\\outside", "a\\b", "file:stream", "nul", "NUL.txt", "com1", "LPT\u00B2.log", "end.", "end ", "a*", "\u0001")
        val plain = listOf(".", "file", "file.txt", "com", "com10", "console", ".hidden", "a b")

        assertEquals(refused.map { false }, refused.map(::isPlainWindowsName))
        assertEquals(plain.map { true }, plain.map(::isPlainWindowsName))
    }
}
