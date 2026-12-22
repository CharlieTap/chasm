package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.system1.internal.Termination
import io.github.charlietap.chasm.wasi.internal.Errno

internal class ProcessSyscalls(
    private val session: Session,
) {

    fun exit(code: Int): Nothing {
        session.terminate(Termination.Exit(code))
    }

    fun raise(): Errno {
        return Errno.NOSYS
    }

    fun yield(): Errno {
        return Errno.SUCCESS
    }
}
