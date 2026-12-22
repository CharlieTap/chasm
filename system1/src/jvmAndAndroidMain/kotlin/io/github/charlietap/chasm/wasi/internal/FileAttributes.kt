package io.github.charlietap.chasm.wasi.internal

import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.attribute.BasicFileAttributeView
import java.nio.file.attribute.BasicFileAttributes
import java.nio.file.attribute.FileTime
import java.util.concurrent.TimeUnit

private const val UNIX_VIEW = "unix"
private const val UNIX_ATTRIBUTES = "unix:dev,ino,mode,nlink,size,lastAccessTime,lastModifiedTime,ctime"
private const val MODE_TYPE_MASK = 0xF000

internal fun Stat.readFrom(path: Path) {
    if (UNIX_VIEW in path.fileSystem.supportedFileAttributeViews()) {
        readUnixAttributes(Files.readAttributes(path, UNIX_ATTRIBUTES, NOFOLLOW_LINKS))
    } else {
        readBasicAttributes(Files.readAttributes(path, BasicFileAttributes::class.java, NOFOLLOW_LINKS))
    }
}

internal fun Stat.readFromSameFile(
    path: Path,
    attributes: BasicFileAttributes,
) {

    readBasicAttributes(attributes)

    val detailed = try {
        Files.readAttributes(path, "$UNIX_ATTRIBUTES,fileKey", NOFOLLOW_LINKS)
    } catch (_: IOException) {
        return
    }

    if (detailed["fileKey"] == attributes.fileKey()) {
        readUnixAttributes(detailed)
    }
}

internal fun BasicFileAttributeView.setTimes(
    accessTime: Long,
    modificationTime: Long,
    timestampFlags: Int,
) {

    if (readAttributes().isOther) {
        throw UnsupportedOperationException("a device or pipe keeps its times")
    }

    val now = FileTime.fromMillis(System.currentTimeMillis())

    val accessed = when {
        timestampFlags and TimestampFlags.ACCESS_TIME != 0 -> FileTime.from(accessTime, TimeUnit.NANOSECONDS)
        timestampFlags and TimestampFlags.ACCESS_TIME_NOW != 0 -> now
        else -> null
    }
    val modified = when {
        timestampFlags and TimestampFlags.MODIFICATION_TIME != 0 -> FileTime.from(modificationTime, TimeUnit.NANOSECONDS)
        timestampFlags and TimestampFlags.MODIFICATION_TIME_NOW != 0 -> now
        else -> null
    }

    if (accessed != null || modified != null) {
        setTimes(modified, accessed, null)
    }
}

private fun Stat.readBasicAttributes(attributes: BasicFileAttributes) {
    device = 0
    inode = attributes.fileKey()?.hashCode()?.toLong() ?: 0
    type = when {
        attributes.isRegularFile -> Filetype.REGULAR_FILE
        attributes.isDirectory -> Filetype.DIRECTORY
        attributes.isSymbolicLink -> Filetype.SYMBOLIC_LINK
        else -> Filetype.UNKNOWN
    }
    linkCount = 1
    size = attributes.size()
    accessTime = attributes.lastAccessTime().to(TimeUnit.NANOSECONDS)
    modificationTime = attributes.lastModifiedTime().to(TimeUnit.NANOSECONDS)
    changeTime = modificationTime
}

private fun Stat.readUnixAttributes(attributes: Map<String, Any>) {
    device = (attributes.getValue("dev") as Number).toLong()
    inode = (attributes.getValue("ino") as Number).toLong()
    type = filetypeOf(attributes.getValue("mode") as Int)
    linkCount = (attributes.getValue("nlink") as Number).toLong()
    size = attributes.getValue("size") as Long
    accessTime = (attributes.getValue("lastAccessTime") as FileTime).to(TimeUnit.NANOSECONDS)
    modificationTime = (attributes.getValue("lastModifiedTime") as FileTime).to(TimeUnit.NANOSECONDS)
    changeTime = (attributes.getValue("ctime") as FileTime).to(TimeUnit.NANOSECONDS)
}

private fun filetypeOf(mode: Int): Filetype {
    return when (mode and MODE_TYPE_MASK) {
        0x2000 -> Filetype.CHARACTER_DEVICE
        0x4000 -> Filetype.DIRECTORY
        0x6000 -> Filetype.BLOCK_DEVICE
        0x8000 -> Filetype.REGULAR_FILE
        0xA000 -> Filetype.SYMBOLIC_LINK
        0xC000 -> Filetype.SOCKET_STREAM
        else -> Filetype.UNKNOWN
    }
}
