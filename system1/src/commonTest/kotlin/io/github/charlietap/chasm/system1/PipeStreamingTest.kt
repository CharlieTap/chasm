package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.system1.fixture.bothOutputsGuest
import io.github.charlietap.chasm.system1.fixture.echoGuest
import io.github.charlietap.chasm.system1.fixture.guestTest
import io.github.charlietap.chasm.system1.fixture.readToEnd
import io.github.charlietap.chasm.wasi.WasiInput
import io.github.charlietap.chasm.wasi.WasiOutput
import io.github.charlietap.chasm.wasi.WasiPipe
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PipeStreamingTest {

    @Test
    fun `a guest echoes a megabyte through two small pipes`() {

        lateinit var input: WasiPipe
        lateinit var output: WasiPipe
        val config = {
            input = WasiPipe(capacity = 4096)
            output = WasiPipe(capacity = 4096)
            WasiConfig(stdin = WasiInput.Pipe(input), stdout = WasiOutput.Pipe(output))
        }

        guestTest(echoGuest(), config) { guest ->
            withContext(Dispatchers.Default) {

                val source = ByteArray(1 shl 20) { index -> (index % 251).toByte() }
                launch {
                    val _ = input.write(source)
                    input.close()
                }
                val echoed = async { output.readToEnd() }

                val result = guest.wasi.start(guest.instance)
                guest.wasi.close()

                assertEquals(ChasmResult.Success(0), result)
                assertContentEquals(source, echoed.await())
            }
        }
    }

    @Test
    fun `one pipe as both outputs ends once the guest closed both`() {

        lateinit var output: WasiPipe
        val config = {
            output = WasiPipe()
            WasiConfig(stdout = WasiOutput.Pipe(output), stderr = WasiOutput.Pipe(output))
        }

        guestTest(bothOutputsGuest(), config) { guest ->
            withContext(Dispatchers.Default) {

                val running = async { guest.wasi.start(guest.instance) }

                val received = output.readToEnd().decodeToString()
                val stillRunning = running.isActive
                running.cancelAndJoin()

                assertEquals("abc", received)
                assertTrue(stillRunning)
            }
        }
    }
}
