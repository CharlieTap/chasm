package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.system1.internal.DescriptorTable
import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.system1.internal.syscall.DirectoryEntryWriter
import io.github.charlietap.chasm.system1.internal.syscall.FileSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.PathSyscalls
import io.github.charlietap.chasm.wasi.internal.path.PathResolver

internal fun pathSyscalls(
    session: Session,
    table: DescriptorTable,
): PathSyscalls {
    return PathSyscalls(session, table, PathResolver(maxExpansions = 40))
}

internal fun fileSyscalls(
    session: Session,
    table: DescriptorTable,
): FileSyscalls {
    return FileSyscalls(session, table, DirectoryEntryWriter(session.memory))
}
