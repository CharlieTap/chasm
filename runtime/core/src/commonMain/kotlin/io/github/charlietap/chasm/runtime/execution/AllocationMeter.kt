package io.github.charlietap.chasm.runtime.execution

import io.github.charlietap.chasm.InternalChasmApi
import kotlin.jvm.JvmField

@InternalChasmApi
class AllocationMeter(
    headroom: Long,
) {

    @JvmField
    var remaining: Long = headroom
}
