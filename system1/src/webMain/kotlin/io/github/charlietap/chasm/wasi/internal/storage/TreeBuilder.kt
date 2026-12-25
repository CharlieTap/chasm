package io.github.charlietap.chasm.wasi.internal.storage

import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.Uint8Array
import io.github.charlietap.chasm.wasi.internal.descriptor.DirectoryNode
import io.github.charlietap.chasm.wasi.internal.descriptor.FileNode
import io.github.charlietap.chasm.wasi.internal.descriptor.LinkNode
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryNode
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryTree
import kotlin.js.get
import kotlin.js.length

internal class TreeBuilder(
    private val records: FolderRecords,
    created: Long,
) {

    private val tree = MemoryTree(created)
    private val directories = hashMapOf("" to tree.root)
    private val nodes = hashMapOf<Long, MemoryNode>(tree.root.inode to tree.root)
    private val contents = HashMap<Long, Uint8Array>()

    fun build(): MemoryTree {

        for (index in 0 until records.contents.length) {
            val content = checkNotNull(records.contents[index])
            contents[content.inode.toLong()] = content.bytes
        }
        for (index in 0 until records.entries.length) {
            addEntry(checkNotNull(records.entries[index]))
        }

        return tree
    }

    private fun addEntry(entry: EntryRecord) {

        val inode = entry.inode.toLong()
        val known = nodes[inode]
        val node = known ?: newNode(entry, inode)

        if (entry.path.isNotEmpty()) {
            val parent = directories.getValue(entry.path.substringBeforeLast('/', ""))
            parent.attach(entry.path.substringAfterLast('/'), node)
            if (known != null) {
                node.linkCount++
            }
        }

        node.accessTime = entry.accessTime.toLong()
        node.modificationTime = entry.modificationTime.toLong()
        node.changeTime = entry.changeTime.toLong()
    }

    private fun newNode(
        entry: EntryRecord,
        inode: Long,
    ): MemoryNode {

        val node = when (entry.type.toByte()) {
            Filetype.DIRECTORY.code -> DirectoryNode(tree, inode, created = 0, parent = null)
            Filetype.SYMBOLIC_LINK.code -> LinkNode(tree, inode, created = 0, target = entry.target)
            else -> FileNode(tree, inode, created = 0)
        }

        if (node is DirectoryNode) {
            directories[entry.path] = node
        }
        if (node is FileNode) {
            node.bytes.adopt(contents.getValue(inode))
            node.contentSaved = true
        }

        nodes[inode] = node
        tree.reserveInode(inode)

        return node
    }
}
