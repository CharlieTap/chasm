package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi
import kotlin.jvm.JvmInline

@InternalChasmApi
@JvmInline
value class RTT(val value: Int)

@InternalChasmApi
val TypeWord.rtt: RTT
    get() = RTT(id)
