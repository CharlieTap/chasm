package io.github.charlietap.chasm.wasi.internal.descriptor

import io.github.charlietap.chasm.wasi.internal.DescriptorFlags
import io.github.charlietap.chasm.wasi.internal.OpenFlags
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.OpenOption
import java.nio.file.StandardOpenOption

internal fun openOptions(
    openFlags: Int,
    descriptorFlags: Int,
    canRead: Boolean,
    canWrite: Boolean,
    isNew: Boolean,
): Set<OpenOption> {

    val truncates = openFlags and OpenFlags.TRUNCATE != 0
    val exclusive = openFlags and OpenFlags.EXCLUSIVE != 0
    val writes = canWrite || isNew || truncates

    val options = mutableSetOf<OpenOption>(NOFOLLOW_LINKS)
    if (canRead || !writes) {
        options += StandardOpenOption.READ
    }
    if (writes) {
        options += StandardOpenOption.WRITE
    }
    if (isNew) {
        options += if (exclusive) StandardOpenOption.CREATE_NEW else StandardOpenOption.CREATE
    }
    if (truncates) {
        options += StandardOpenOption.TRUNCATE_EXISTING
    }
    if (descriptorFlags and (DescriptorFlags.SYNC or DescriptorFlags.READ_SYNC) != 0) {
        options += StandardOpenOption.SYNC
    }
    if (descriptorFlags and DescriptorFlags.DATA_SYNC != 0) {
        options += StandardOpenOption.DSYNC
    }

    return options
}
