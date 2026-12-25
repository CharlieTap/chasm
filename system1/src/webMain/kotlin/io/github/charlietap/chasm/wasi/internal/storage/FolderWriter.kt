package io.github.charlietap.chasm.wasi.internal.storage

import io.github.charlietap.chasm.wasi.internal.await
import io.github.charlietap.chasm.wasi.internal.descriptor.DirectoryNode
import io.github.charlietap.chasm.wasi.internal.descriptor.FileNode
import io.github.charlietap.chasm.wasi.internal.descriptor.LinkNode
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryNode
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryTree
import kotlin.js.JsArray
import kotlin.js.JsNumber
import kotlin.js.length
import kotlin.js.set
import kotlin.js.toJsNumber

internal class FolderWriter(
    private val database: FolderDatabase,
    private val folder: String,
    private val tree: MemoryTree,
) {

    private var storedInodes = fileInodes()

    suspend fun write() {

        val inodes = HashSet<Long>()
        val changedFiles = ArrayList<FileNode>()
        val entries = JsArray<EntryRecord>()
        val contents = JsArray<ContentRecord>()
        val removedInodes = JsArray<JsNumber>()

        forEachNode { path, node ->
            entries[entries.length] = recordOf(path, node)
            if (node is FileNode && inodes.add(node.inode) && !node.contentSaved) {
                contents[contents.length] = contentRecord(node.inode.toDouble(), node.bytes.view())
                node.contentSaved = true
                changedFiles += node
            }
        }
        for (inode in storedInodes - inodes) {
            removedInodes[removedInodes.length] = inode.toDouble().toJsNumber()
        }

        try {
            val _ = writeFolder(database, folder, folderChanges(entries, contents, removedInodes)).await()
            storedInodes = inodes
        } catch (exception: StorageException) {
            for (file in changedFiles) {
                file.contentSaved = false
            }
            throw exception
        }
    }

    private fun recordOf(
        path: String,
        node: MemoryNode,
    ): EntryRecord {
        return entryRecord(
            path = path,
            type = node.type.code.toInt(),
            inode = node.inode.toDouble(),
            target = (node as? LinkNode)?.target.orEmpty(),
            accessTime = node.accessTime.toString(),
            modificationTime = node.modificationTime.toString(),
            changeTime = node.changeTime.toString(),
        )
    }

    private fun fileInodes(): Set<Long> {

        val inodes = HashSet<Long>()
        forEachNode { _, node ->
            if (node is FileNode) {
                val _ = inodes.add(node.inode)
            }
        }

        return inodes
    }

    private inline fun forEachNode(action: (path: String, node: MemoryNode) -> Unit) {

        val remaining = ArrayDeque<Pair<String, MemoryNode>>()
        remaining += "" to tree.root

        while (remaining.isNotEmpty()) {
            val (path, node) = remaining.removeLast()
            action(path, node)
            if (node is DirectoryNode) {
                node.forEachChild { name, child ->
                    val childPath = if (path.isEmpty()) name else "$path/$name"
                    remaining += childPath to child
                }
            }
        }
    }
}
