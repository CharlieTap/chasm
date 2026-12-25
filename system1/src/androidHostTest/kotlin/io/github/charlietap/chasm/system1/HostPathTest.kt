package io.github.charlietap.chasm.system1

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class HostPathTest {

    @Test
    fun `a host path that is not a full path is refused`() = runTest {

        val preopen = PreopenDirectory(".")

        val refused = wasi(WasiConfig(preopens = listOf(preopen)))

        assertIs<WasiResult.Error<PreopenError>>(refused)
        assertIs<PreopenError.Unavailable>(refused.error)
        assertEquals(preopen, refused.error.preopen)
        assertEquals(
            "cannot open .: pass a full path on this platform, such as one inside the app's files directory",
            refused.error.message,
        )
    }

    @Test
    fun `a plain name opens in memory`() = runTest {

        val opened = wasi(WasiConfig(preopens = listOf(PreopenDirectory("notes")), fileSystem = InMemoryFileSystem()))

        assertIs<WasiResult.Success<Wasi>>(opened)
        opened.result.close()
    }
}
