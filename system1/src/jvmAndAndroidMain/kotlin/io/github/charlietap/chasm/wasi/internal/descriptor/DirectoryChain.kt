package io.github.charlietap.chasm.wasi.internal.descriptor

import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributes

internal class DirectoryChain(
    private val directory: Path,
    private val parent: DirectoryChain? = null,
) {

    private val identity = if (parent == null) identify() else null

    fun enter(name: String): DirectoryChain {
        return if (name == ".") this else DirectoryChain(path(name), this)
    }

    fun leaf(name: String): Path {

        val path = directory.fileSystem.getPath(name)
        require(path.nameCount == 1 && path.toString() == name) { "$name is more than one name" }
        require(directory.fileSystem.separator != "\\" || isPlainWindowsName(name)) { "$name is reserved" }

        return path
    }

    fun path(name: String): Path {
        return directory.resolve(leaf(name))
    }

    fun verifiedPath(name: String): Path {

        val chains = generateSequence(this) { chain -> chain.parent }.toList()
        for (chain in chains.asReversed()) {
            if (!chain.isUnchanged()) {
                throw NoSuchFileException(chain.directory.toString())
            }
        }

        return path(name)
    }

    private fun isUnchanged(): Boolean {
        return if (parent == null) {
            identify() == identity
        } else {
            Files.isDirectory(directory, NOFOLLOW_LINKS)
        }
    }

    private fun identify(): Any {
        return Files.readAttributes(directory, BasicFileAttributes::class.java).fileKey() ?: directory.toRealPath()
    }
}
