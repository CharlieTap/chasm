package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.descriptor.DirectoryChain
import io.github.charlietap.chasm.wasi.internal.descriptor.NioDirectory
import io.github.charlietap.chasm.wasi.internal.descriptor.PathDirectoryAccess
import kotlinx.io.files.Path
import java.nio.file.Paths

internal actual val directoryOpeners: List<(path: Path) -> Directory> = listOf(
    ::openedDirectory,
    { path ->
        val chain = DirectoryChain(Paths.get(path.toString()).toRealPath())
        NioDirectory(PathDirectoryAccess(chain))
    },
)
