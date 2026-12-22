package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.DescriptorTable
import io.github.charlietap.chasm.wasi.internal.Errno

internal class SocketSyscalls(
    private val table: DescriptorTable,
) {

    fun refuse(fd: Int): Errno {
        return if (table[fd] == null) Errno.BADF else Errno.NOTSOCK
    }
}
