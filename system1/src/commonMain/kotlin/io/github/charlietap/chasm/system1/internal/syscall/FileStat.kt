package io.github.charlietap.chasm.system1.internal.syscall

import io.github.charlietap.chasm.system1.internal.StatLayout
import io.github.charlietap.chasm.wasi.internal.GuestMemory
import io.github.charlietap.chasm.wasi.internal.Stat
import io.github.charlietap.chasm.wasi.internal.TimestampFlags

private const val ACCESS_FLAGS = TimestampFlags.ACCESS_TIME or TimestampFlags.ACCESS_TIME_NOW
private const val MODIFICATION_FLAGS = TimestampFlags.MODIFICATION_TIME or TimestampFlags.MODIFICATION_TIME_NOW

internal fun GuestMemory.writeStat(
    pointer: Int,
    stat: Stat,
) {
    writeLong(pointer + StatLayout.DEVICE, stat.device)
    writeLong(pointer + StatLayout.INODE, stat.inode)
    writeLong(pointer + StatLayout.FILETYPE, stat.type.code.toLong())
    writeLong(pointer + StatLayout.LINK_COUNT, stat.linkCount)
    writeLong(pointer + StatLayout.FILE_SIZE, stat.size)
    writeLong(pointer + StatLayout.ACCESS_TIME, stat.accessTime)
    writeLong(pointer + StatLayout.MODIFICATION_TIME, stat.modificationTime)
    writeLong(pointer + StatLayout.CHANGE_TIME, stat.changeTime)
}

internal fun validTimestampFlags(flags: Int): Boolean {
    return flags and (ACCESS_FLAGS or MODIFICATION_FLAGS).inv() == 0 &&
        flags and ACCESS_FLAGS != ACCESS_FLAGS &&
        flags and MODIFICATION_FLAGS != MODIFICATION_FLAGS
}
