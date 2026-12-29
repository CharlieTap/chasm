package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.bindgen.fixture.savesModule
import io.github.charlietap.chasm.system1.InMemoryFileSystem
import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.system1.WasiConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals

class WasiCancellationTest {

    @Test
    fun a_cancel_on_the_way_back_to_the_caller_closes_wasi() = runTest {

        val config = WasiConfig(preopens = listOf(PreopenDirectory("saves")), fileSystem = InMemoryFileSystem())
        val saves = mutableListOf<UnboxedCall>()
        val scope = CoroutineScope(Job())
        val created = scope.async {
            instantiate(savesModule(), emptyList(), config, stacktraces = false) { instance ->
                saves += instance.function("save").apply { invoke() }
                scope.cancel()
            }
        }
        assertFailsWith<CancellationException> { created.await() }

        val save = saves.single()
        val beforeClosing = save.readI32(0)
        val afterClosing = runCatching {
            save.invoke()
            save.readI32(0)
        }

        assertEquals(0, beforeClosing)
        assertNotEquals(0, afterClosing.getOrDefault(-1))
    }
}
