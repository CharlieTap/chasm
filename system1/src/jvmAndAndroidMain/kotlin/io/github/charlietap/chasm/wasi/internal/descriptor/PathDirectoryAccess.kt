package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.readFrom
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.DirectoryStream
import java.nio.file.FileSystemException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.BasicFileAttributes

internal class PathDirectoryAccess(
    override val chain: DirectoryChain,
) : DirectoryAccess {

    override fun verifiedPath(name: String): Path {
        return chain.verifiedPath(name)
    }

    override fun enter(name: String): DirectoryAccess {

        val attributes = Files.readAttributes(verifiedPath(name), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        if (!attributes.isDirectory) {
            throw FileSystemException(name, null, "is not a directory")
        }

        return PathDirectoryAccess(chain.enter(name))
    }

    override fun openStream(): DirectoryStream<Path> {
        return Files.newDirectoryStream(verifiedPath("."))
    }

    override fun openChannel(
        name: String,
        options: Set<OpenOption>,
    ): FileChannel {
        return FileChannel.open(verifiedPath(name), options)
    }

    override fun readStat(
        name: String,
        destination: Stat,
    ) {
        destination.readFrom(verifiedPath(name))
    }

    override fun timesView(name: String): BasicFileAttributeView {
        return Files.getFileAttributeView(verifiedPath(name), BasicFileAttributeView::class.java, NOFOLLOW_LINKS)
    }

    override fun deleteFile(name: String) {

        val path = verifiedPath(name)
        if (Files.isDirectory(path, NOFOLLOW_LINKS)) {
            throw FileSystemException(name, null, "is a directory")
        }

        Files.delete(path)
    }

    override fun deleteDirectory(name: String) {

        val path = verifiedPath(name)
        if (Files.exists(path, NOFOLLOW_LINKS) && !Files.isDirectory(path, NOFOLLOW_LINKS)) {
            throw FileSystemException(name, null, "is not a directory")
        }

        Files.delete(path)
    }

    override fun move(
        name: String,
        target: DirectoryAccess,
        targetName: String,
    ) {

        if (target !is PathDirectoryAccess) {
            throw AtomicMoveNotSupportedException(name, targetName, "the directories are reached differently")
        }

        val _ = Files.move(verifiedPath(name), target.verifiedPath(targetName), ATOMIC_MOVE)
    }

    override fun close() {
    }
}
