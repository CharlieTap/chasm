package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.system1.fixture.clockReaderGuest
import io.github.charlietap.chasm.system1.fixture.fileBlocksGuest
import io.github.charlietap.chasm.system1.fixture.guestTest
import io.github.charlietap.chasm.system1.fixture.lineWriterGuest
import io.github.charlietap.chasm.system1.fixture.pathChurnGuest
import io.github.charlietap.chasm.system1.fixture.readToEnd
import io.github.charlietap.chasm.system1.fixture.withTemporaryDirectory
import kotlinx.coroutines.async
import kotlinx.io.files.SystemFileSystem
import kotlin.test.Test
import kotlin.test.assertEquals

class SyscallLoopTest {

    @Test
    fun `a guest writes two thousand lines in order`() {

        lateinit var output: WasiPipe
        val config = {
            output = WasiPipe()
            WasiConfig(stdout = WasiOutput.Pipe(output))
        }

        guestTest(lineWriterGuest(), config) { guest ->

            val received = async { output.readToEnd() }
            val result = guest.wasi.start(guest.store, guest.instance)
            guest.wasi.close()

            val expected = List(2000) { number -> number.toString().padStart(4, '0').padEnd(63, '.') }
            assertEquals(ChasmResult.Success(0), result)
            assertEquals(expected, received.await().decodeToString().trimEnd().lines())
        }
    }

    @Test
    fun `the monotonic clock never goes back over ten thousand reads`() {
        guestTest(clockReaderGuest()) { guest ->
            assertEquals(ChasmResult.Success(0), guest.wasi.start(guest.store, guest.instance))
        }
    }

    @Test
    fun `a guest reads back the megabyte it wrote in blocks`() = withTemporaryDirectory { directory ->

        val config = { WasiConfig(preopens = listOf(PreopenDirectory(hostPath = directory.toString(), guestPath = "/"))) }

        guestTest(fileBlocksGuest(), config) { guest ->
            assertEquals(ChasmResult.Success(0), guest.wasi.start(guest.store, guest.instance))
            assertEquals(emptyList(), SystemFileSystem.list(directory).toList())
        }
    }

    @Test
    fun `a guest creates renames lists and removes files over and over`() = withTemporaryDirectory { directory ->

        val config = { WasiConfig(preopens = listOf(PreopenDirectory(hostPath = directory.toString(), guestPath = "/"))) }

        guestTest(pathChurnGuest(), config) { guest ->
            assertEquals(ChasmResult.Success(0), guest.wasi.start(guest.store, guest.instance))
            assertEquals(emptyList(), SystemFileSystem.list(directory).toList())
        }
    }

    @Test
    fun `a guest does the same on files in memory`() {

        lateinit var files: InMemoryFileSystem
        val config = {
            files = InMemoryFileSystem()
            WasiConfig(preopens = listOf(PreopenDirectory("disk")), fileSystem = files)
        }

        for (bytes in listOf(fileBlocksGuest(), pathChurnGuest())) {
            guestTest(bytes, config) { guest ->
                assertEquals(ChasmResult.Success(0), guest.wasi.start(guest.store, guest.instance))
                assertEquals(emptyList(), files.list("disk"))
            }
        }
    }
}
