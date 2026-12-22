package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.fixture.onesRandom
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.wasi.internal.Errno
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

class RandomSyscallsTest {

    @Test
    fun `get fills more than one scratch array and nothing past the end`() {

        val session = sessionInCall()
        val filled = ByteArray(10_002)

        val errno = RandomSyscalls(session, onesRandom()).get(1, 10_000)
        session.memory.read(0, filled, 0, filled.size)

        assertEquals(Errno.SUCCESS, errno)
        assertContentEquals(ByteArray(10_002) { index -> if (index in 1..10_000) -1 else 0 }, filled)
    }

    @Test
    fun `get faults outside the memory`() {

        val session = sessionInCall()

        val errno = RandomSyscalls(session, Random(0)).get(1, session.memory.size)

        assertEquals(Errno.FAULT, errno)
    }
}
