package io.github.charlietap.chasm.compiled.internal

import java.nio.file.FileSystems
import java.nio.file.Path
import java.security.CodeSource
import java.security.cert.Certificate

internal class FileCodeSources {

    fun source(path: Path): CodeSource? {

        if (path.fileSystem != FileSystems.getDefault()) {
            return null
        }

        return CodeSource(path.toAbsolutePath().toUri().toURL(), null as Array<Certificate>?)
    }
}
