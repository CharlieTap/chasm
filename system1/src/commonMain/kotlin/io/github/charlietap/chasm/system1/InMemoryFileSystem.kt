package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.SystemRealtimeClock
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.descriptor.DirectoryNode
import io.github.charlietap.chasm.wasi.internal.descriptor.FileNode
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryDirectory
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryTree

public class InMemoryFileSystem : WasiFileSystem() {

    private val systemClock = SystemRealtimeClock()
    private val tree = MemoryTree(systemClock.nanoseconds())

    public fun createDirectory(path: String) {
        requireNotNull(tree.makeDirectory(path, systemClock.nanoseconds())) { "$path passes through a file or a .. part" }
    }

    public fun writeFile(
        path: String,
        bytes: ByteArray,
    ) {
        require(tree.putFile(path, bytes, systemClock.nanoseconds())) { "$path is a folder, or passes through a file or a .. part" }
    }

    public fun readFile(path: String): ByteArray? {
        return (tree.find(path) as? FileNode)?.bytes?.toByteArray()
    }

    public fun list(path: String): List<String> {
        return (tree.find(path) as? DirectoryNode)?.names.orEmpty()
    }

    override fun open(
        preopen: PreopenDirectory,
        clock: WasiClock,
    ): Outcome<Directory> {

        val directory = tree.makeDirectory(preopen.hostPath, clock.nanoseconds()) ?: return Errno.NOTDIR

        return Value(MemoryDirectory(tree, directory, clock))
    }
}
