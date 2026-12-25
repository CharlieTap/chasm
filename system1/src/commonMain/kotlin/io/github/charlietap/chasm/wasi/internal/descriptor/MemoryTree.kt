package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.path.pathParts

internal class MemoryTree(
    created: Long,
) {

    var storage: TreeStorage? = null

    private var nextInode = 1L

    val root = DirectoryNode(this, newInode(), created, parent = null)

    fun newInode(): Long {
        return nextInode++
    }

    fun reserveInode(inode: Long) {
        nextInode = maxOf(nextInode, inode + 1)
    }

    fun markChanged() {
        storage?.markChanged()
    }

    fun sync(): Errno {
        return storage?.sync() ?: Errno.SUCCESS
    }

    fun find(path: String): MemoryNode? {

        var current: MemoryNode = root
        for (name in pathParts(path)) {
            val directory = current as? DirectoryNode ?: return null
            current = directory.child(name) ?: return null
        }

        return current
    }

    fun makeDirectory(
        path: String,
        now: Long,
    ): DirectoryNode? {
        return makeDirectory(pathParts(path), now)
    }

    fun putFile(
        path: String,
        content: ByteArray,
        now: Long,
    ): Boolean {

        val names = pathParts(path)
        if (names.isEmpty() || names.last() == "..") {
            return false
        }

        val directory = makeDirectory(names.dropLast(1), now) ?: return false
        val replaced = directory.child(names.last())
        if (replaced is DirectoryNode) {
            return false
        }
        if (replaced != null) {
            directory.remove(names.last(), now)
            replaced.linkCount--
            replaced.markChanged(now)
        }

        directory.put(names.last(), FileNode(this, newInode(), now, content), now)

        return true
    }

    private fun makeDirectory(
        names: List<String>,
        now: Long,
    ): DirectoryNode? {

        if (".." in names) {
            return null
        }

        var current = root
        for (name in names) {
            when (val child = current.child(name)) {
                is DirectoryNode -> current = child
                null -> {
                    val created = DirectoryNode(this, newInode(), now, current)
                    current.put(name, created, now)
                    current = created
                }
                else -> return null
            }
        }

        return current
    }
}
