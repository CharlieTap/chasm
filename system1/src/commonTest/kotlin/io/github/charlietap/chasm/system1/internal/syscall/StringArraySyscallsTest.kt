package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.wasi.internal.Errno
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class StringArraySyscallsTest {

    @Test
    fun `sizes counts the strings and their bytes with a terminator each`() {

        val session = sessionInCall()
        val syscalls = StringArraySyscalls(session, listOf("app", "é"))

        val errno = syscalls.sizes(0, 4)

        assertEquals(Errno.SUCCESS, errno)
        assertEquals(2, session.memory.readInt(0))
        assertEquals(7, session.memory.readInt(4))
    }

    @Test
    fun `get writes the pointers and the strings`() {

        val session = sessionInCall()
        val syscalls = StringArraySyscalls(session, listOf("app", "b"))
        val strings = ByteArray(6)

        val errno = syscalls.get(0, 100)
        session.memory.read(100, strings, 0, strings.size)

        assertEquals(Errno.SUCCESS, errno)
        assertEquals(listOf(100, 104), listOf(session.memory.readInt(0), session.memory.readInt(4)))
        assertContentEquals("app\u0000b\u0000".encodeToByteArray(), strings)
    }

    @Test
    fun `a result outside the memory faults`() {

        val session = sessionInCall()
        val syscalls = StringArraySyscalls(session, listOf("app"))

        assertEquals(Errno.FAULT, syscalls.sizes(session.memory.size - 3, 0))
        assertEquals(Errno.FAULT, syscalls.sizes(0, session.memory.size - 3))
        assertEquals(Errno.FAULT, syscalls.get(session.memory.size - 3, 0))
        assertEquals(Errno.FAULT, syscalls.get(0, session.memory.size - 3))
    }
}
