package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.system1.fixture.closeStreamsGuest
import io.github.charlietap.chasm.system1.fixture.guestTest
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.wasi.WasiInput
import io.github.charlietap.chasm.wasi.WasiOutput
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.descriptor.Writable
import io.github.charlietap.chasm.wasi.internal.standardOutput
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class InheritedStreamTest {

    @Test
    fun `the host's streams stay open after the guest and the Wasi close them`() = guestTest(
        bytes = closeStreamsGuest(),
        config = { WasiConfig(stdin = WasiInput.Inherited, stdout = WasiOutput.Inherited, stderr = WasiOutput.Inherited) },
    ) { guest ->

        val result = guest.wasi.start(guest.instance)
        guest.wasi.close()

        val session = sessionInCall()
        val text = "inherited\n".encodeToByteArray()
        session.memory.writeInt(0, 8)
        session.memory.writeInt(4, text.size)
        session.memory.write(8, text, 0, text.size)
        val loaded = session.vectors.load(session.memory, 0, 1)
        val written = assertIs<Writable>(standardOutput()).write(session.memory, session.vectors)

        assertEquals(ChasmResult.Success(0), result)
        assertEquals(Errno.SUCCESS, loaded)
        assertEquals(text.size.toLong(), written.word)
    }
}
