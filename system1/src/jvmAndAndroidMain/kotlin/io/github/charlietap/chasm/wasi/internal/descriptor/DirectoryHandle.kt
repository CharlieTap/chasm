package io.github.charlietap.chasm.wasi.internal.descriptor

import java.io.IOException
import java.nio.file.FileSystemException
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.SecureDirectoryStream
import java.nio.file.attribute.BasicFileAttributeView

internal class DirectoryHandle(
    val stream: SecureDirectoryStream<Path>,
    val identity: Any?,
) {

    private var users = 1
    private var lastEntered: DirectoryHandle? = null

    fun enter(name: Path): DirectoryHandle {

        val attributes = stream
            .getFileAttributeView(name, BasicFileAttributeView::class.java, NOFOLLOW_LINKS)
            .readAttributes()
        if (!attributes.isDirectory) {
            throw FileSystemException(name.toString(), null, "is not a directory")
        }

        val entered = lastEntered
            ?.takeIf { known -> known.identity != null && known.identity == attributes.fileKey() }
            ?: open(name)
        entered.users++

        return entered
    }

    fun release() {

        users--

        if (users == 0) {
            lastEntered?.release()
            stream.close()
        }
    }

    private fun open(name: Path): DirectoryHandle {

        val opened = directoryHandle(stream.newDirectoryStream(name, NOFOLLOW_LINKS))
        val previous = lastEntered
        lastEntered = opened
        previous?.release()

        return opened
    }
}

internal fun directoryHandle(stream: SecureDirectoryStream<Path>): DirectoryHandle {
    return try {
        val attributes = stream.getFileAttributeView(BasicFileAttributeView::class.java).readAttributes()
        DirectoryHandle(stream, attributes.fileKey())
    } catch (exception: IOException) {
        stream.close()
        throw exception
    }
}
