package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.wasi.internal.descriptor.Descriptor

internal class DescriptorEntry(
    val descriptor: Descriptor,
    val canRead: Boolean,
    val canWrite: Boolean,
    var flags: Int = 0,
    val readOnly: Boolean = false,
    val guestPath: ByteArray? = null,
)
