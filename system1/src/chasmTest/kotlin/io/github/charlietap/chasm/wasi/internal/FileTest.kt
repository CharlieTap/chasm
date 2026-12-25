package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.fixture.directoryTest
import io.github.charlietap.chasm.system1.fixture.readBytes
import io.github.charlietap.chasm.system1.fixture.readText
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.fixture.writeBytes
import io.github.charlietap.chasm.system1.fixture.writeText
import io.github.charlietap.chasm.system1.fixture.writeVector
import io.github.charlietap.chasm.wasi.internal.descriptor.File
import kotlinx.io.files.Path
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

class FileTest {

    @Test
    fun `reads and writes move through several vectors`() = directoryTest { base, path ->

        val session = sessionInCall()
        val memory = session.memory
        val _ = session.writeText(100, "abcdef")
        session.writeVector(0, 100, 2)
        session.writeVector(1, 0, 0)
        session.writeVector(2, 102, 4)
        assertEquals(Errno.SUCCESS, session.loadVectors(0, 3))
        val file = assertIs<Value<File>>(base.open("file", OpenFlags.CREATE, 0, canRead = true, canWrite = true)).value

        assertEquals(6, file.write(memory, session.vectors).word)
        assertEquals(0, file.read(memory, session.vectors).word)
        assertEquals(1, file.seek(-5, SeekOrigin.CURRENT).word)
        assertEquals(5, file.read(memory, session.vectors).word)
        val _ = file.close()

        assertEquals("bcdeff", session.readText(100, 6))
        assertContentEquals("abcdef".encodeToByteArray(), Path(path, "file").readBytes())
    }

    @Test
    fun `a read over its own vectors still fills the vectors it was given`() = directoryTest { base, path ->

        Path(path, "file").writeBytes(ByteArray(16) { -1 } + "abcd".encodeToByteArray())
        val session = sessionInCall()
        session.writeVector(0, 0, 16)
        session.writeVector(1, 100, 4)
        assertEquals(Errno.SUCCESS, session.loadVectors(0, 2))
        val file = assertIs<Value<File>>(base.open("file", 0, 0, canRead = true, canWrite = false)).value

        assertEquals(20, file.read(session.memory, session.vectors).word)
        assertEquals("abcd", session.readText(100, 4))
        val _ = file.close()
    }

    @Test
    fun `positional transfers keep the position and stop at the end`() = directoryTest { base, path ->

        Path(path, "file").writeBytes("0123456789".encodeToByteArray())
        val session = sessionInCall()
        session.writeVector(0, 100, 3)
        session.writeVector(1, 103, 3)
        assertEquals(Errno.SUCCESS, session.loadVectors(0, 2))
        val file = assertIs<Value<File>>(base.open("file", 0, 0, canRead = true, canWrite = true)).value

        assertEquals(4, file.readAt(session.memory, session.vectors, 6).word)
        assertEquals("6789", session.readText(100, 4))
        assertEquals(0, file.readAt(session.memory, session.vectors, 50).word)
        assertEquals(6, file.writeAt(session.memory, session.vectors, 8).word)
        assertEquals(0, file.tell().word)
        val _ = file.close()

        assertEquals(14, Path(path, "file").readBytes().size)
    }

    @Test
    fun `seek refuses a position before the start`() = directoryTest { base, path ->

        Path(path, "file").writeBytes(ByteArray(10))
        val file = assertIs<Value<File>>(base.open("file", 0, 0, canRead = true, canWrite = false)).value

        assertEquals(8, file.seek(-2, SeekOrigin.END).word)
        assertEquals(Errno.INVAL, file.seek(-9, SeekOrigin.CURRENT).errno)
        assertEquals(8, file.tell().word)
        assertEquals(100, file.seek(100, SeekOrigin.START).word)
        val _ = file.close()
    }

    @Test
    fun `resize shortens and extends with zeros and keeps the position`() = directoryTest { base, path ->

        val filePath = Path(path, "file")
        filePath.writeBytes(byteArrayOf(1, 2, 3, 4))
        val file = assertIs<Value<File>>(base.open("file", 0, 0, canRead = true, canWrite = true)).value
        val _ = file.seek(4, SeekOrigin.START)

        assertEquals(Errno.SUCCESS, file.resize(2))
        assertEquals(4, file.tell().word)
        assertEquals(Errno.SUCCESS, file.resize(5))
        assertEquals(listOf(Errno.SUCCESS, Errno.SUCCESS), listOf(file.sync(), file.syncData()))
        val _ = file.close()

        assertContentEquals(byteArrayOf(1, 2, 0, 0, 0), filePath.readBytes())
    }

    @Test
    fun `an operation the access does not allow is a bad descriptor`() = directoryTest { base, path ->

        Path(path, "file").writeBytes(byteArrayOf(1))
        val session = sessionInCall()
        session.writeVector(0, 100, 1)
        assertEquals(Errno.SUCCESS, session.loadVectors(0, 1))
        val file = assertIs<Value<File>>(base.open("file", 0, 0, canRead = true, canWrite = false)).value

        assertEquals(Errno.BADF, file.write(session.memory, session.vectors).errno)
        assertEquals(Errno.SUCCESS, file.close())
        assertEquals(Errno.BADF, file.read(session.memory, session.vectors).errno)
    }

    @Test
    fun `a removed file stays usable while it is open`() = directoryTest { base, path ->

        Path(path, "file").writeBytes("content".encodeToByteArray())
        val session = sessionInCall()
        session.writeVector(0, 100, 7)
        assertEquals(Errno.SUCCESS, session.loadVectors(0, 1))
        val file = assertIs<Value<File>>(base.open("file", 0, 0, canRead = true, canWrite = false)).value

        assertEquals(Errno.SUCCESS, base.unlink("file"))
        assertEquals(Errno.NOENT, base.stat("file", Stat()))
        assertEquals(7, file.read(session.memory, session.vectors).word)
        assertEquals("content", session.readText(100, 7))
        val _ = file.close()
    }
}
