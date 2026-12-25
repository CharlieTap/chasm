package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.system1.WasiClock
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.OpenFlags
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.Value

internal class MemoryDirectory(
    val tree: MemoryTree,
    private val node: DirectoryNode,
    private val clock: WasiClock,
) : Directory {

    override val type = Filetype.DIRECTORY

    override fun openDirectory(name: String): Outcome<Directory> {
        return when (val child = node.child(name)) {
            null -> Errno.NOENT
            is DirectoryNode -> Value(MemoryDirectory(tree, child, clock))
            is LinkNode -> Errno.LOOP
            is FileNode -> Errno.NOTDIR
        }
    }

    override fun readLink(name: String): Outcome<String> {
        return when (val child = node.child(name)) {
            null -> Errno.NOENT
            is LinkNode -> Value(child.target)
            else -> Errno.INVAL
        }
    }

    override fun open(
        name: String,
        openFlags: Int,
        descriptorFlags: Int,
        canRead: Boolean,
        canWrite: Boolean,
    ): Outcome<Descriptor> {

        val child = node.child(name)
        val creates = openFlags and OpenFlags.CREATE != 0
        val truncates = openFlags and OpenFlags.TRUNCATE != 0

        return when {
            child == null && creates -> createFile(name, descriptorFlags)
            child == null -> Errno.NOENT
            creates && openFlags and OpenFlags.EXCLUSIVE != 0 -> Errno.EXIST
            child is DirectoryNode && (creates || truncates) -> Errno.ISDIR
            child is DirectoryNode -> Value(MemoryDirectory(tree, child, clock))
            child !is FileNode -> Errno.LOOP
            openFlags and OpenFlags.DIRECTORY != 0 -> Errno.NOTDIR
            else -> openFile(child, truncates, canWrite, descriptorFlags)
        }
    }

    override fun stat(
        name: String,
        destination: Stat,
    ): Errno {

        val child = node.child(name) ?: return Errno.NOENT
        child.writeStat(destination)

        return Errno.SUCCESS
    }

    override fun stat(destination: Stat): Errno {
        node.writeStat(destination)
        return Errno.SUCCESS
    }

    override fun setTimes(
        name: String,
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {

        val child = node.child(name) ?: return Errno.NOENT
        child.setTimes(accessTime, modificationTime, timestampFlags, clock.nanoseconds())

        return Errno.SUCCESS
    }

    override fun setTimes(
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        node.setTimes(accessTime, modificationTime, timestampFlags, clock.nanoseconds())
        return Errno.SUCCESS
    }

    override fun createDirectory(name: String): Errno {
        return add(name) { now -> DirectoryNode(tree, tree.newInode(), now, node) }
    }

    override fun symlink(
        targetPath: String,
        name: String,
    ): Errno {
        return add(name) { now -> LinkNode(tree, tree.newInode(), now, targetPath) }
    }

    override fun removeDirectory(name: String): Errno {

        val child = node.child(name) ?: return Errno.NOENT
        if (child !is DirectoryNode) {
            return Errno.NOTDIR
        }
        if (!child.isEmpty) {
            return Errno.NOTEMPTY
        }

        node.remove(name, clock.nanoseconds())
        child.linkCount = 0

        return Errno.SUCCESS
    }

    override fun unlink(name: String): Errno {

        val child = node.child(name) ?: return Errno.NOENT
        if (child is DirectoryNode) {
            return Errno.ISDIR
        }

        val now = clock.nanoseconds()
        node.remove(name, now)
        child.linkCount--
        child.markChanged(now)

        return Errno.SUCCESS
    }

    override fun link(
        name: String,
        targetDirectory: Directory,
        targetName: String,
    ): Errno {

        val source = node.child(name) ?: return Errno.NOENT
        val target = sameTree(targetDirectory) ?: return Errno.XDEV
        if (source is DirectoryNode) {
            return Errno.PERM
        }

        return target.add(targetName) { now ->
            source.linkCount++
            source.markChanged(now)
            source
        }
    }

    override fun rename(
        name: String,
        targetDirectory: Directory,
        targetName: String,
    ): Errno {

        val source = node.child(name) ?: return Errno.NOENT
        val target = sameTree(targetDirectory)?.node ?: return Errno.XDEV
        val replaced = target.child(targetName)
        if (source === replaced) {
            return Errno.SUCCESS
        }
        val problem = renameProblem(source, target, replaced)
        if (problem != null) {
            return problem
        }

        val now = clock.nanoseconds()
        node.remove(name, now)
        if (replaced != null) {
            target.remove(targetName, now)
            replaced.linkCount = if (replaced is DirectoryNode) 0 else replaced.linkCount - 1
            replaced.markChanged(now)
        }
        target.put(targetName, source, now)
        source.markChanged(now)

        return Errno.SUCCESS
    }

    override fun sync(): Errno {
        return tree.sync()
    }

    override fun readEntries(
        cookie: Long,
        sink: DirectorySink,
    ): Errno {
        node.readEntries(cookie, sink)
        return Errno.SUCCESS
    }

    override fun close(): Errno {
        return Errno.SUCCESS
    }

    private fun createFile(
        name: String,
        descriptorFlags: Int,
    ): Outcome<Descriptor> {

        if (node.isRemoved) {
            return Errno.NOENT
        }

        val now = clock.nanoseconds()
        val file = FileNode(tree, tree.newInode(), now)
        node.put(name, file, now)

        return Value(MemoryFile(tree, file, descriptorFlags, clock))
    }

    private fun openFile(
        file: FileNode,
        truncates: Boolean,
        canWrite: Boolean,
        descriptorFlags: Int,
    ): Outcome<Descriptor> {

        if (truncates && !canWrite) {
            return Errno.ACCES
        }
        if (truncates) {
            file.bytes.resize(0)
            file.markWritten(clock.nanoseconds())
        }

        return Value(MemoryFile(tree, file, descriptorFlags, clock))
    }

    private inline fun add(
        name: String,
        create: (now: Long) -> MemoryNode,
    ): Errno {

        if (node.child(name) != null) {
            return Errno.EXIST
        }
        if (node.isRemoved) {
            return Errno.NOENT
        }

        val now = clock.nanoseconds()
        node.put(name, create(now), now)

        return Errno.SUCCESS
    }

    private fun sameTree(directory: Directory): MemoryDirectory? {
        return (directory as? MemoryDirectory)?.takeIf { other -> other.tree === tree }
    }

    private fun renameProblem(
        source: MemoryNode,
        target: DirectoryNode,
        replaced: MemoryNode?,
    ): Errno? {
        return when {
            target.isRemoved -> Errno.NOENT
            source === node -> Errno.BUSY
            source is DirectoryNode && target.isInside(source) -> Errno.INVAL
            source is DirectoryNode && replaced is DirectoryNode && !replaced.isEmpty -> Errno.NOTEMPTY
            source is DirectoryNode && replaced != null && replaced !is DirectoryNode -> Errno.NOTDIR
            source !is DirectoryNode && replaced is DirectoryNode -> Errno.ISDIR
            else -> null
        }
    }
}
