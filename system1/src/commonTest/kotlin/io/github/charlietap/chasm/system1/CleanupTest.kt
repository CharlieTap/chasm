package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.system1.fixture.collectGarbage
import io.github.charlietap.chasm.system1.fixture.collectUntil
import io.github.charlietap.chasm.system1.fixture.descriptorEntry
import io.github.charlietap.chasm.system1.fixture.descriptorTable
import io.github.charlietap.chasm.system1.fixture.dropGuest
import io.github.charlietap.chasm.system1.fixture.dropSession
import io.github.charlietap.chasm.system1.fixture.engines
import io.github.charlietap.chasm.system1.fixture.fakeStream
import io.github.charlietap.chasm.system1.fixture.guest
import io.github.charlietap.chasm.system1.fixture.yieldGuest
import io.github.charlietap.chasm.system1.internal.DescriptorRelease
import io.github.charlietap.chasm.wasi.WasiOutput
import io.github.charlietap.chasm.wasi.WasiPipe
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertTrue

class CleanupTest {

    @Test
    fun `release closes every descriptor once`() {

        val stream = fakeStream()
        val release = DescriptorRelease(descriptorTable(descriptorEntry(stream)))

        release.release()
        release.release()

        assertEquals(1, stream.closeCount)
    }

    @Test
    fun `a collected session closes its descriptors once`() = runTest {

        val stream = fakeStream()
        dropSession(descriptorTable(descriptorEntry(stream)))

        val closed = collectUntil { stream.closeCount > 0 }
        collectGarbage()

        assertTrue(closed)
        assertEquals(1, stream.closeCount)
    }

    @Test
    fun `an instance keeps its descriptors open after the Wasi is dropped`() = runTest {
        for (engine in engines) {

            val pipe = WasiPipe()
            val instance = guest(engine, yieldGuest(), WasiConfig(stdout = WasiOutput.Pipe(pipe))).instance

            val closed = collectUntil(attempts = 5) { pipe.tryRead(ByteArray(1)) < 0 }
            val result = function(instance, "yield")()

            assertFalse(closed, engine.name)
            assertIs<ChasmResult.Success<*>>(result)
        }
    }

    @Test
    fun `dropping the instance and the Wasi closes the descriptors`() = runTest {
        for (engine in engines) {

            val pipe = WasiPipe()
            dropGuest(engine, yieldGuest(), WasiConfig(stdout = WasiOutput.Pipe(pipe)))

            val closed = collectUntil { pipe.tryRead(ByteArray(1)) < 0 }

            assertTrue(closed, engine.name)
        }
    }
}
