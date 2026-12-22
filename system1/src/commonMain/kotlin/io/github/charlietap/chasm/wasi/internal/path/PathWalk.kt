package io.github.charlietap.chasm.wasi.internal.path

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory

internal class PathWalk(
    private val base: Directory,
    path: String,
    maxExpansions: Int,
) : AutoCloseable {

    private val pending = ArrayDeque<String>()
    private val opened = ArrayDeque<Directory>()
    private var remainingExpansions = maxExpansions

    var mustBeDirectory = false
        private set

    val directory: Directory
        get() {
            return opened.lastOrNull() ?: base
        }

    val finished: Boolean
        get() {
            return pending.isEmpty()
        }

    init {
        splice(path)
    }

    fun next(): String {
        return pending.removeFirstOrNull() ?: "."
    }

    fun enter(name: String): Errno {
        return when (val entered = directory.openDirectory(name)) {
            is Value -> {
                opened.add(entered.value)
                Errno.SUCCESS
            }
            is Errno -> entered
        }
    }

    fun leave(): Errno {

        val left = opened.removeLastOrNull() ?: return Errno.PERM
        left.close()

        return Errno.SUCCESS
    }

    fun expand(name: String): Errno {

        if (remainingExpansions == 0) {
            return Errno.LOOP
        }
        remainingExpansions--

        val target = when (val read = directory.readLink(name)) {
            is Value -> read.value
            is Errno -> return read
        }
        if (target.startsWith('/')) {
            return Errno.PERM
        }

        splice(target)

        return Errno.SUCCESS
    }

    override fun close() {
        while (opened.isNotEmpty()) {
            opened.removeLast().close()
        }
    }

    private fun splice(path: String) {

        val components = path.split('/')
        if (finished && components.last() in listOf("", ".")) {
            mustBeDirectory = true
        }

        for (component in components.asReversed()) {
            if (component.isNotEmpty() && component != ".") {
                pending.addFirst(component)
            }
        }
    }
}
