package io.github.charlietap.chasm.system1.internal

import kotlin.experimental.ExperimentalNativeApi

@OptIn(ExperimentalNativeApi::class)
internal actual fun needsFullHostPath(): Boolean {
    return Platform.osFamily == OsFamily.IOS
}
