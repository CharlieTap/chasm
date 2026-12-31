package io.github.charlietap.chasm.type.table

import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.identityHashCode

@OptIn(ExperimentalNativeApi::class)
internal actual fun identityHashCode(value: Any): Int {
    return value.identityHashCode()
}
