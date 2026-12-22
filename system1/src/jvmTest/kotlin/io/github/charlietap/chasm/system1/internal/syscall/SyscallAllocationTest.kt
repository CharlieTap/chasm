package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.fixture.allocatedBytes
import io.github.charlietap.chasm.system1.fixture.descriptorEntry
import io.github.charlietap.chasm.system1.fixture.descriptorTable
import io.github.charlietap.chasm.system1.fixture.directoryTest
import io.github.charlietap.chasm.system1.fixture.fileSyscalls
import io.github.charlietap.chasm.system1.fixture.sessionInCall
import io.github.charlietap.chasm.system1.fixture.writeVector
import io.github.charlietap.chasm.system1.internal.ClockId
import io.github.charlietap.chasm.system1.internal.Waiter
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.OpenFlags
import io.github.charlietap.chasm.wasi.internal.SeekOrigin
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.descriptor.File
import kotlin.random.Random
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

class SyscallAllocationTest {

    @Test
    fun `calls a guest makes often allocate nothing`() = directoryTest { directory, _ ->

        val file = assertIs<Value<File>>(directory.open("data", OpenFlags.CREATE, 0, canRead = true, canWrite = true)).value
        val table = descriptorTable(descriptorEntry(file))
        val session = sessionInCall(table)
        val config = WasiConfig()
        val clocks = ClockSyscalls(session, config.realtime, config.monotonic)
        val descriptors = DescriptorSyscalls(session, table, Waiter(session))
        val fileSyscalls = fileSyscalls(session, table)
        val random = RandomSyscalls(session, Random(0))
        session.writeVector(0, 1024, 512)

        val calls = mapOf(
            "fd_write" to { descriptors.write(0, 0, 1, 64) },
            "fd_seek" to { fileSyscalls.seek(0, 0, SeekOrigin.START, 64) },
            "fd_read" to { descriptors.read(0, 0, 1, 64) },
            "clock_time_get" to { clocks.time(ClockId.MONOTONIC, 64) },
            "random_get" to { random.get(2048, 32) },
        )

        val allocated = calls.mapValues { (_, call) ->
            List(2) {
                allocatedBytes(10_000) {
                    check(call() == Errno.SUCCESS)
                }
            }.last()
        }

        assertEquals(calls.mapValues { 0L }, allocated)
        assertEquals(Errno.SUCCESS, descriptors.close(0))
    }
}
