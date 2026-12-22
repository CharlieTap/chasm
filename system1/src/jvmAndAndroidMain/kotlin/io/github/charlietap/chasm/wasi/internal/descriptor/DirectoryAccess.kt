package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Stat
import java.nio.channels.FileChannel
import java.nio.file.DirectoryStream
import java.nio.file.OpenOption
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributeView

internal interface DirectoryAccess : AutoCloseable {

    val chain: DirectoryChain

    fun verifiedPath(name: String): Path

    fun enter(name: String): DirectoryAccess

    fun openStream(): DirectoryStream<Path>

    fun openChannel(
        name: String,
        options: Set<OpenOption>,
    ): FileChannel

    fun readStat(
        name: String,
        destination: Stat,
    )

    fun timesView(name: String): BasicFileAttributeView

    fun deleteFile(name: String)

    fun deleteDirectory(name: String)

    fun move(
        name: String,
        target: DirectoryAccess,
        targetName: String,
    )
}
