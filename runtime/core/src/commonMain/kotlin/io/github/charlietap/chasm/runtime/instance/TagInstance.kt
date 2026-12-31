package io.github.charlietap.chasm.runtime.instance

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.table.RTT

@InternalChasmApi
data class TagInstance(
    val rtt: RTT,
    val parameterCount: Int,
)
