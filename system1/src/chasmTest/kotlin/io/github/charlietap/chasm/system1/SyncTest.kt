package io.github.charlietap.chasm.system1

import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals

class SyncTest {

    @Test
    fun `sync succeeds with nothing to wait for`() = runTest {

        val wasi = wasi().expect("wasi")

        val synced = wasi.sync()
        wasi.close()

        assertEquals(WasiResult.Success(Unit), synced)
    }
}
