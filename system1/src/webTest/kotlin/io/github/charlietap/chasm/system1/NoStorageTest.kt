package io.github.charlietap.chasm.system1

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class NoStorageTest {

    @Test
    fun `a folder is unavailable without IndexedDB and Web Locks`() = runTest {

        val notes = PreopenDirectory("notes")

        val refused = wasi(WasiConfig(preopens = listOf(notes)))

        assertIs<WasiResult.Error<PreopenError>>(refused)
        assertIs<PreopenError.Unavailable>(refused.error)
        assertEquals(notes, refused.error.preopen)
    }
}
