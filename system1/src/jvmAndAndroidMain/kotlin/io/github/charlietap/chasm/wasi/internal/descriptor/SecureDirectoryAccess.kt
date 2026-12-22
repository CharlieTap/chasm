package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.readFromSameFile
import java.nio.channels.FileChannel
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.DirectoryStream
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.BasicFileAttributes

internal class SecureDirectoryAccess(
    override val chain: DirectoryChain,
    private val handle: DirectoryHandle,
) : DirectoryAccess {

    override fun verifiedPath(name: String): Path {

        val path = chain.verifiedPath(name)
        val found = Files.readAttributes(chain.path("."), BasicFileAttributes::class.java, NOFOLLOW_LINKS)
        if (handle.identity != found.fileKey()) {
            throw NoSuchFileException(path.toString())
        }

        return path
    }

    override fun enter(name: String): DirectoryAccess {
        return SecureDirectoryAccess(chain.enter(name), handle.enter(chain.leaf(name)))
    }

    override fun openStream(): DirectoryStream<Path> {
        return handle.stream.newDirectoryStream(chain.leaf("."), NOFOLLOW_LINKS)
    }

    override fun openChannel(
        name: String,
        options: Set<OpenOption>,
    ): FileChannel {
        return handle.stream.newByteChannel(chain.leaf(name), options) as FileChannel
    }

    override fun readStat(
        name: String,
        destination: Stat,
    ) {
        destination.readFromSameFile(chain.path(name), attributeView(name).readAttributes())
    }

    override fun timesView(name: String): BasicFileAttributeView {

        val view = attributeView(name)

        return if (view.readAttributes().isSymbolicLink) {
            Files.getFileAttributeView(verifiedPath(name), BasicFileAttributeView::class.java, NOFOLLOW_LINKS)
        } else {
            view
        }
    }

    override fun deleteFile(name: String) {
        handle.stream.deleteFile(chain.leaf(name))
    }

    override fun deleteDirectory(name: String) {
        handle.stream.deleteDirectory(chain.leaf(name))
    }

    override fun move(
        name: String,
        target: DirectoryAccess,
        targetName: String,
    ) {

        if (target !is SecureDirectoryAccess) {
            throw AtomicMoveNotSupportedException(name, targetName, "the directories are reached differently")
        }

        handle.stream.move(chain.leaf(name), target.handle.stream, target.chain.leaf(targetName))
    }

    override fun close() {
        handle.release()
    }

    private fun attributeView(name: String): BasicFileAttributeView {
        return handle.stream.getFileAttributeView(chain.leaf(name), BasicFileAttributeView::class.java, NOFOLLOW_LINKS)
    }
}
