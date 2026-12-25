package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.TimestampFlags

private const val DEVICE = 1L

internal sealed class MemoryNode(
    private val tree: MemoryTree,
    val inode: Long,
    val type: Filetype,
    created: Long,
) {

    var linkCount = 1L
    var accessTime = created
    var modificationTime = created
    var changeTime = created

    abstract val size: Long

    fun markModified(now: Long) {
        modificationTime = now
        markChanged(now)
    }

    fun markChanged(now: Long) {
        changeTime = now
        tree.markChanged()
    }

    fun setTimes(
        access: Long,
        modification: Long,
        flags: Int,
        now: Long,
    ) {

        when {
            flags and TimestampFlags.ACCESS_TIME_NOW != 0 -> accessTime = now
            flags and TimestampFlags.ACCESS_TIME != 0 -> accessTime = access
        }
        when {
            flags and TimestampFlags.MODIFICATION_TIME_NOW != 0 -> modificationTime = now
            flags and TimestampFlags.MODIFICATION_TIME != 0 -> modificationTime = modification
        }

        markChanged(now)
    }

    fun writeStat(destination: Stat) {
        destination.device = DEVICE
        destination.inode = inode
        destination.type = type
        destination.linkCount = linkCount
        destination.size = size
        destination.accessTime = accessTime
        destination.modificationTime = modificationTime
        destination.changeTime = changeTime
    }
}

internal class FileNode(
    tree: MemoryTree,
    inode: Long,
    created: Long,
    content: ByteArray = ByteArray(0),
) : MemoryNode(tree, inode, Filetype.REGULAR_FILE, created) {

    val bytes = MemoryBytes(content)
    var contentSaved = false

    override val size: Long
        get() {
            return bytes.size.toLong()
        }

    fun markWritten(now: Long) {
        contentSaved = false
        markModified(now)
    }
}

internal class LinkNode(
    tree: MemoryTree,
    inode: Long,
    created: Long,
    val target: String,
) : MemoryNode(tree, inode, Filetype.SYMBOLIC_LINK, created) {

    override val size = target.encodeToByteArray().size.toLong()
}
