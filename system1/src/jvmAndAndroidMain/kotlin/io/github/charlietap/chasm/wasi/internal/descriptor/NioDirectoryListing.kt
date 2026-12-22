package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.errnoOf
import java.nio.file.DirectoryStream
import java.nio.file.Path

internal class NioDirectoryListing {

    private var names: List<String>? = null

    fun serve(
        directory: Directory,
        cookie: Long,
        sink: DirectorySink,
        openStream: () -> DirectoryStream<Path>,
    ): Errno {

        if (cookie < 0) {
            return Errno.INVAL
        }

        return errnoOf {

            val served = names?.takeIf { cookie > 0 } ?: readNames(openStream)
            names = served

            val stat = Stat()
            var next = cookie
            var accepting = true
            while (accepting && next < served.size) {

                val name = served[next.toInt()]
                next++

                val found = if (name == "..") {
                    directory.stat(stat)
                } else {
                    directory.stat(name, stat)
                }
                if (found == Errno.SUCCESS) {
                    accepting = sink.accept(next, stat.inode, stat.type, name)
                } else if (found != Errno.NOENT) {
                    accepting = sink.accept(next, 0, Filetype.UNKNOWN, name)
                }
            }
        }
    }

    private fun readNames(openStream: () -> DirectoryStream<Path>): List<String> {
        return openStream().use { stream ->
            stream.mapTo(mutableListOf(".", "..")) { path -> path.fileName.toString() }
        }
    }
}
