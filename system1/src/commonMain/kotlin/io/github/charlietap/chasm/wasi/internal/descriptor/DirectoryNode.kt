package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Filetype

private const val SELF_COOKIE = 1L
private const val PARENT_COOKIE = 2L

internal class DirectoryNode(
    tree: MemoryTree,
    inode: Long,
    created: Long,
    private var parent: DirectoryNode?,
) : MemoryNode(tree, inode, Filetype.DIRECTORY, created) {

    private val entries = LinkedHashMap<String, Entry>()
    private var lastCookie = PARENT_COOKIE

    init {
        linkCount = 2
    }

    override val size = 0L

    val isEmpty: Boolean
        get() {
            return entries.isEmpty()
        }

    val isRemoved: Boolean
        get() {
            return linkCount == 0L
        }

    val names: List<String>
        get() {
            return entries.keys.toList()
        }

    fun child(name: String): MemoryNode? {
        return if (name == ".") this else entries[name]?.node
    }

    fun put(
        name: String,
        node: MemoryNode,
        now: Long,
    ) {
        attach(name, node)
        markModified(now)
    }

    fun attach(
        name: String,
        node: MemoryNode,
    ) {

        lastCookie++
        entries[name] = Entry(lastCookie, node)
        if (node is DirectoryNode) {
            node.parent = this
            linkCount++
        }
    }

    fun forEachChild(action: (name: String, node: MemoryNode) -> Unit) {
        for ((name, entry) in entries) {
            action(name, entry.node)
        }
    }

    fun remove(
        name: String,
        now: Long,
    ) {

        val removed = entries.remove(name) ?: return
        if (removed.node is DirectoryNode) {
            linkCount--
        }

        markModified(now)
    }

    fun isInside(directory: DirectoryNode): Boolean {

        var current: DirectoryNode? = this
        while (current != null && current !== directory) {
            current = current.parent
        }

        return current != null
    }

    fun readEntries(
        cookie: Long,
        sink: DirectorySink,
    ) {

        if (cookie < SELF_COOKIE && !sink.accept(SELF_COOKIE, inode, type, ".")) {
            return
        }
        if (cookie < PARENT_COOKIE && !sink.accept(PARENT_COOKIE, parent?.inode ?: inode, type, "..")) {
            return
        }

        for ((name, entry) in entries) {
            if (entry.cookie > cookie && !sink.accept(entry.cookie, entry.node.inode, entry.node.type, name)) {
                return
            }
        }
    }

    private class Entry(
        val cookie: Long,
        val node: MemoryNode,
    )
}
