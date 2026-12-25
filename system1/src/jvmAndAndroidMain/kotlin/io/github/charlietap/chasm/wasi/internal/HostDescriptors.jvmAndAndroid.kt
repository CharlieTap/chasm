package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.wasi.internal.descriptor.Descriptor
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.descriptor.DirectoryChain
import io.github.charlietap.chasm.wasi.internal.descriptor.HostInput
import io.github.charlietap.chasm.wasi.internal.descriptor.HostOutput
import io.github.charlietap.chasm.wasi.internal.descriptor.NioDirectory
import io.github.charlietap.chasm.wasi.internal.descriptor.PathDirectoryAccess
import io.github.charlietap.chasm.wasi.internal.descriptor.SecureDirectoryAccess
import io.github.charlietap.chasm.wasi.internal.descriptor.directoryHandle
import java.nio.file.Files
import java.nio.file.Paths
import java.nio.file.SecureDirectoryStream

internal actual fun openPreopen(preopen: PreopenDirectory): Outcome<Directory> {
    return outcomeOf {

        val root = Paths.get(preopen.hostPath).toRealPath()
        val chain = DirectoryChain(root)
        val stream = Files.newDirectoryStream(root)
        val access = if (stream is SecureDirectoryStream) {
            SecureDirectoryAccess(chain, directoryHandle(stream))
        } else {
            stream.close()
            PathDirectoryAccess(chain)
        }

        NioDirectory(access)
    }
}

internal actual fun standardInput(): Descriptor {
    return HostInput(System.`in`)
}

internal actual fun standardOutput(): Descriptor {
    return HostOutput(System.out)
}

internal actual fun standardError(): Descriptor {
    return HostOutput(System.err)
}
