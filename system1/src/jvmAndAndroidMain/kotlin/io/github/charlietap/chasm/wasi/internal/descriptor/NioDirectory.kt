package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.OpenFlags
import io.github.charlietap.chasm.wasi.internal.Outcome
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.errnoOf
import io.github.charlietap.chasm.wasi.internal.outcomeOf
import io.github.charlietap.chasm.wasi.internal.setTimes
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.StandardOpenOption

internal class NioDirectory(
    private val access: DirectoryAccess,
) : Directory {

    override val type: Filetype = Filetype.DIRECTORY

    private val listing = NioDirectoryListing()

    override fun openDirectory(name: String): Outcome<Directory> {
        return outcomeOf<Directory> {
            NioDirectory(access.enter(name))
        }.orClassified(name) { type ->
            when (type) {
                Filetype.SYMBOLIC_LINK -> Errno.LOOP
                Filetype.DIRECTORY -> Errno.IO
                else -> Errno.NOTDIR
            }
        }
    }

    override fun readLink(name: String): Outcome<String> {
        return outcomeOf { Files.readSymbolicLink(access.verifiedPath(name)).toString() }
    }

    override fun open(
        name: String,
        openFlags: Int,
        descriptorFlags: Int,
        canRead: Boolean,
        canWrite: Boolean,
    ): Outcome<Descriptor> {

        val found = Stat()
        val errno = stat(name, found)
        val creates = openFlags and OpenFlags.CREATE != 0
        val truncates = openFlags and OpenFlags.TRUNCATE != 0
        val directoryOnly = openFlags and OpenFlags.DIRECTORY != 0

        return when {
            errno == Errno.NOENT && creates -> openFile(name, openFlags, descriptorFlags, canRead, canWrite, existing = null)
            errno != Errno.SUCCESS -> errno
            creates && openFlags and OpenFlags.EXCLUSIVE != 0 -> Errno.EXIST
            found.type == Filetype.SYMBOLIC_LINK -> Errno.LOOP
            found.type == Filetype.DIRECTORY && (creates || truncates || canWrite && !directoryOnly) -> Errno.ISDIR
            found.type == Filetype.DIRECTORY -> openDirectory(name)
            directoryOnly -> Errno.NOTDIR
            found.type == Filetype.REGULAR_FILE || found.type == Filetype.CHARACTER_DEVICE -> {
                openFile(name, openFlags, descriptorFlags, canRead, canWrite, existing = found)
            }
            else -> Errno.NOTSUP
        }
    }

    override fun stat(
        name: String,
        destination: Stat,
    ): Errno {
        return errnoOf { access.readStat(name, destination) }
    }

    override fun stat(destination: Stat): Errno {
        return stat(".", destination)
    }

    override fun setTimes(
        name: String,
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        return errnoOf { access.timesView(name).setTimes(accessTime, modificationTime, timestampFlags) }
    }

    override fun setTimes(
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        return setTimes(".", accessTime, modificationTime, timestampFlags)
    }

    override fun createDirectory(name: String): Errno {
        return errnoOf { val _ = Files.createDirectory(access.verifiedPath(name)) }
    }

    override fun removeDirectory(name: String): Errno {

        if (name == ".") {
            return Errno.INVAL
        }

        return errnoOf { access.deleteDirectory(name) }.orClassified(name) { type ->
            if (type == Filetype.DIRECTORY) Errno.IO else Errno.NOTDIR
        }
    }

    override fun unlink(name: String): Errno {
        return errnoOf { access.deleteFile(name) }.orClassified(name) { type ->
            if (type == Filetype.DIRECTORY) Errno.ISDIR else Errno.IO
        }
    }

    override fun symlink(
        targetPath: String,
        name: String,
    ): Errno {
        return errnoOf {
            val path = access.verifiedPath(name)
            val _ = Files.createSymbolicLink(path, path.fileSystem.getPath(targetPath))
        }
    }

    override fun link(
        name: String,
        targetDirectory: Directory,
        targetName: String,
    ): Errno {

        val target = targetDirectory as NioDirectory
        val source = Stat()
        val errno = stat(name, source)

        return when {
            errno != Errno.SUCCESS -> errno
            source.type == Filetype.DIRECTORY -> Errno.PERM
            source.type == Filetype.SYMBOLIC_LINK -> copyLink(name, target, targetName)
            source.type != Filetype.REGULAR_FILE -> Errno.NOTSUP
            else -> errnoOf {
                val _ = Files.createLink(target.access.verifiedPath(targetName), access.verifiedPath(name))
            }
        }
    }

    override fun rename(
        name: String,
        targetDirectory: Directory,
        targetName: String,
    ): Errno {

        val target = targetDirectory as NioDirectory
        val errno = errnoOf { access.move(name, target.access, targetName) }

        return errno.orClassified(name) { type ->

            val replaced = Stat()
            val replaces = target.stat(targetName, replaced) == Errno.SUCCESS
            val movesDirectory = type == Filetype.DIRECTORY

            when {
                movesDirectory && !replaces -> Errno.INVAL
                movesDirectory && replaced.type == Filetype.DIRECTORY -> Errno.NOTEMPTY
                movesDirectory -> Errno.NOTDIR
                replaces && replaced.type == Filetype.DIRECTORY -> Errno.ISDIR
                else -> Errno.IO
            }
        }
    }

    override fun sync(): Errno {
        return errnoOf {
            FileChannel.open(access.verifiedPath("."), StandardOpenOption.READ).use { channel -> channel.force(true) }
        }
    }

    override fun readEntries(
        cookie: Long,
        sink: DirectorySink,
    ): Errno {
        return listing.serve(this, cookie, sink) { access.openStream() }
    }

    override fun close(): Errno {
        return errnoOf { access.close() }
    }

    private fun copyLink(
        name: String,
        target: NioDirectory,
        targetName: String,
    ): Errno {
        return when (val linked = readLink(name)) {
            is Value -> target.symlink(linked.value, targetName)
            is Errno -> linked
        }
    }

    private fun openFile(
        name: String,
        openFlags: Int,
        descriptorFlags: Int,
        canRead: Boolean,
        canWrite: Boolean,
        existing: Stat?,
    ): Outcome<Descriptor> {
        return outcomeOf<Descriptor> {

            val options = openOptions(openFlags, descriptorFlags, canRead, canWrite, isNew = existing == null)
            val channel = access.openChannel(name, options)
            val statWhenOpened = try {
                existing ?: Stat().also { created -> access.readStat(name, created) }
            } catch (exception: Exception) {
                channel.close()
                throw exception
            }

            NioFile(channel, access.chain, name, statWhenOpened, descriptorFlags)
        }.orClassified(name) { type ->
            if (type == Filetype.SYMBOLIC_LINK) Errno.LOOP else Errno.IO
        }
    }

    private inline fun <T : Outcome<*>> T.orClassified(
        name: String,
        classify: (type: Filetype) -> T,
    ): T {

        if (this != Errno.IO) {
            return this
        }

        val found = Stat()

        return if (stat(name, found) == Errno.SUCCESS) {
            classify(found.type)
        } else {
            this
        }
    }
}
