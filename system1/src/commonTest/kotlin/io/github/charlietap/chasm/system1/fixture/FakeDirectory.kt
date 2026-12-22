package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.OpenFlags
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.descriptor.Descriptor
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.descriptor.DirectorySink

internal class FakeDirectory(
    val children: MutableMap<String, FakeNode>,
) : FakeNode,
    Directory {

    override val type: Filetype = Filetype.DIRECTORY

    override val openHandles: Int
        get() {
            return ownHandles + children.values.sumOf { child -> child.openHandles }
        }

    private var ownHandles = 0

    override fun openDirectory(name: String): Outcome<Directory> {
        return when (val child = child(name)) {
            null -> Errno.NOENT
            is FakeDirectory -> {
                child.ownHandles++
                Value(child)
            }
            is FakeFile -> Errno.NOTDIR
            is FakeLink -> Errno.LOOP
        }
    }

    override fun readLink(name: String): Outcome<String> {
        return when (val child = child(name)) {
            null -> Errno.NOENT
            is FakeLink -> Value(child.target)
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

        val child = child(name)
        val creates = openFlags and OpenFlags.CREATE != 0

        return when {
            child == null && !creates -> Errno.NOENT
            child == null -> Value(fakeFile().also { file -> children[name] = file }.open())
            creates && openFlags and OpenFlags.EXCLUSIVE != 0 -> Errno.EXIST
            child is FakeLink -> Errno.LOOP
            child is FakeFile && openFlags and OpenFlags.DIRECTORY != 0 -> Errno.NOTDIR
            child is FakeFile -> Value(child.open())
            else -> openDirectory(name)
        }
    }

    override fun stat(
        name: String,
        destination: Stat,
    ): Errno {

        val child = child(name) ?: return Errno.NOENT
        destination.clear()
        destination.type = child.type
        destination.size = (child as? FakeFile)?.content?.size?.toLong() ?: 0

        return Errno.SUCCESS
    }

    override fun stat(destination: Stat): Errno {
        return stat(".", destination)
    }

    override fun setTimes(
        name: String,
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        val file = child(name) as? FakeFile ?: return Errno.SUCCESS
        return file.setTimes(accessTime, modificationTime, timestampFlags)
    }

    override fun setTimes(
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        return Errno.SUCCESS
    }

    override fun createDirectory(name: String): Errno {
        return add(name, fakeDirectory())
    }

    override fun removeDirectory(name: String): Errno {

        val child = child(name) ?: return Errno.NOENT
        if (child !is FakeDirectory) {
            return Errno.NOTDIR
        }

        val _ = children.remove(name)

        return Errno.SUCCESS
    }

    override fun unlink(name: String): Errno {

        val child = child(name) ?: return Errno.NOENT
        if (child is FakeDirectory) {
            return Errno.ISDIR
        }

        val _ = children.remove(name)

        return Errno.SUCCESS
    }

    override fun symlink(
        targetPath: String,
        name: String,
    ): Errno {
        return add(name, fakeLink(targetPath))
    }

    override fun link(
        name: String,
        targetDirectory: Directory,
        targetName: String,
    ): Errno {
        val child = child(name) ?: return Errno.NOENT
        return (targetDirectory as FakeDirectory).add(targetName, child)
    }

    override fun rename(
        name: String,
        targetDirectory: Directory,
        targetName: String,
    ): Errno {
        val child = children.remove(name) ?: return Errno.NOENT
        (targetDirectory as FakeDirectory).children[targetName] = child
        return Errno.SUCCESS
    }

    override fun sync(): Errno {
        return Errno.SUCCESS
    }

    override fun readEntries(
        cookie: Long,
        sink: DirectorySink,
    ): Errno {

        val entries = listOf("." to this, ".." to this) + children.toList()
        var next = cookie
        var accepting = true
        while (accepting && next < entries.size) {
            val (name, node) = entries[next.toInt()]
            next++
            accepting = sink.accept(next, inode = next * 10, node.type, name)
        }

        return Errno.SUCCESS
    }

    override fun close(): Errno {
        ownHandles--
        return Errno.SUCCESS
    }

    private fun child(name: String): FakeNode? {
        return if (name == ".") this else children[name]
    }

    private fun add(
        name: String,
        node: FakeNode,
    ): Errno {

        if (name in children) {
            return Errno.EXIST
        }

        children[name] = node

        return Errno.SUCCESS
    }
}
