package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.fixture.directoryTest
import io.github.charlietap.chasm.system1.fixture.readText
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.fixture.writeBytes
import io.github.charlietap.chasm.system1.fixture.writeVector
import io.github.charlietap.chasm.wasi.internal.descriptor.File
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class PosixFileTest {

    @Test
    fun `a transfer larger than the host allows is shortened`() = directoryTest { base, path ->

        Path(path, "file").writeBytes("content".encodeToByteArray())
        val session = sessionInCall(pages = 16384u)
        repeat(3) { index -> session.writeVector(index, 64, session.memory.size - 64) }
        assertEquals(Errno.SUCCESS, session.loadVectors(0, 3))
        val file = assertIs<Value<File>>(base.open("file", 0, 0, canRead = true, canWrite = false)).value

        assertEquals(7, file.read(session.memory, session.vectors).word)
        assertEquals("content", session.readText(64, 7))
        val _ = file.close()
    }
}
