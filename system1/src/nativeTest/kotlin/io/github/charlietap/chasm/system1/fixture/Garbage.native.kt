@file:OptIn(NativeRuntimeApi::class)

package io.github.charlietap.chasm.system1.fixture

import kotlin.native.runtime.GC
import kotlin.native.runtime.NativeRuntimeApi

internal actual fun collectGarbage() {
    GC.collect()
}
