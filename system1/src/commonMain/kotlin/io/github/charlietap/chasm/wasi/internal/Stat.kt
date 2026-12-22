package io.github.charlietap.chasm.wasi.internal

internal class Stat {
    var device: Long = 0
    var inode: Long = 0
    var type: Filetype = Filetype.UNKNOWN
    var linkCount: Long = 0
    var size: Long = 0
    var accessTime: Long = 0
    var modificationTime: Long = 0
    var changeTime: Long = 0

    fun clear() {
        device = 0
        inode = 0
        type = Filetype.UNKNOWN
        linkCount = 0
        size = 0
        accessTime = 0
        modificationTime = 0
        changeTime = 0
    }

    fun copyFrom(other: Stat) {
        device = other.device
        inode = other.inode
        type = other.type
        linkCount = other.linkCount
        size = other.size
        accessTime = other.accessTime
        modificationTime = other.modificationTime
        changeTime = other.changeTime
    }
}
