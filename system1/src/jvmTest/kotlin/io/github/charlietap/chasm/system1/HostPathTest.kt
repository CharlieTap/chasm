package io.github.charlietap.chasm.system1

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertIs

class HostPathTest {

    @Test
    fun `a relative host path opens`() = runTest {

        val opened = wasi(WasiConfig(preopens = listOf(PreopenDirectory("."))))

        assertIs<WasiResult.Success<Wasi>>(opened)
        opened.result.close()
    }
}
