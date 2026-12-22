package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.Completion
import io.github.charlietap.chasm.wasi.internal.DescriptorFlags
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Filetype
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.IoVectors
import io.github.charlietap.chasm.wasi.internal.SeekOrigin
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.completionOf
import io.github.charlietap.chasm.wasi.internal.errnoOf
import io.github.charlietap.chasm.wasi.internal.readFrom
import io.github.charlietap.chasm.wasi.internal.setTimes
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributeView

internal class NioFile(
    private val channel: FileChannel,
    private val chain: DirectoryChain,
    private val name: String,
    private val statWhenOpened: Stat,
    descriptorFlags: Int,
) : File {

    override val type: Filetype = statWhenOpened.type

    private var appends = descriptorFlags and DescriptorFlags.APPEND != 0

    override fun read(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {
        return completionOf {
            channel.read(memory.views(vectors), 0, vectors.count).coerceAtLeast(0)
        }
    }

    override fun write(
        memory: GuestMemory,
        vectors: IoVectors,
    ): Completion {
        return completionOf {
            if (appends) {
                val _ = channel.position(channel.size())
            }
            channel.write(memory.views(vectors), 0, vectors.count)
        }
    }

    override fun readAt(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Long,
    ): Completion {
        return transferEach(memory, vectors) { view, done -> channel.read(view, offset + done) }
    }

    override fun writeAt(
        memory: GuestMemory,
        vectors: IoVectors,
        offset: Long,
    ): Completion {
        return transferEach(memory, vectors) { view, done -> channel.write(view, offset + done) }
    }

    override fun seek(
        offset: Long,
        origin: Int,
    ): Completion {
        return completionOf {

            val start = when (origin) {
                SeekOrigin.START -> 0L
                SeekOrigin.CURRENT -> channel.position()
                else -> channel.size()
            }
            val target = start + offset
            if (target < 0) {
                return Completion(if (offset < 0) Errno.INVAL else Errno.OVERFLOW)
            }

            val _ = channel.position(target)
            if (type == Filetype.REGULAR_FILE) {
                target
            } else {
                channel.position()
            }
        }
    }

    override fun tell(): Completion {
        return completionOf { channel.position() }
    }

    override fun sync(): Errno {
        return errnoOf { channel.force(true) }
    }

    override fun syncData(): Errno {
        return errnoOf { channel.force(false) }
    }

    override fun resize(size: Long): Errno {
        return errnoOf {
            if (size > channel.size()) {
                val _ = channel.write(ByteBuffer.allocate(1), size - 1)
            } else {
                val position = channel.position()
                val _ = channel.truncate(size).position(position)
            }
        }
    }

    override fun advise(
        offset: Long,
        length: Long,
        advice: Int,
    ): Errno {
        return Errno.SUCCESS
    }

    override fun setFlags(flags: Int): Errno {
        appends = flags and DescriptorFlags.APPEND != 0
        return Errno.SUCCESS
    }

    override fun stat(destination: Stat): Errno {
        return errnoOf {
            if (locate(destination) == null) {
                destination.copyFrom(statWhenOpened)
                destination.linkCount = 0
                destination.size = channel.size()
            }
        }
    }

    override fun setTimes(
        accessTime: Long,
        modificationTime: Long,
        timestampFlags: Int,
    ): Errno {
        return errnoOf {

            val path = locate(Stat()) ?: return Errno.NOENT
            Files
                .getFileAttributeView(path, BasicFileAttributeView::class.java, NOFOLLOW_LINKS)
                .setTimes(accessTime, modificationTime, timestampFlags)
        }
    }

    override fun close(): Errno {
        return errnoOf { channel.close() }
    }

    private inline fun transferEach(
        memory: GuestMemory,
        vectors: IoVectors,
        transfer: (view: ByteBuffer, done: Long) -> Int,
    ): Completion {
        return completionOf {

            val views = memory.views(vectors)
            var done = 0L
            for (index in 0 until vectors.count) {

                val view = views[index]
                if (view.hasRemaining()) {
                    done += try {
                        transfer(view, done).coerceAtLeast(0)
                    } catch (exception: IOException) {
                        if (done == 0L) {
                            throw exception
                        }
                        0
                    }
                }
                if (view.hasRemaining()) {
                    break
                }
            }

            done
        }
    }

    private fun locate(destination: Stat): Path? {

        val path = try {
            chain.verifiedPath(name).also { path -> destination.readFrom(path) }
        } catch (_: NoSuchFileException) {
            return null
        }

        return path.takeIf { destination.device == statWhenOpened.device && destination.inode == statWhenOpened.inode }
    }
}
