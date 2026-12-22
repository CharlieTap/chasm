@file:OptIn(ExperimentalNativeApi::class)

package io.github.charlietap.chasm.system1.internal

import kotlin.experimental.ExperimentalNativeApi
import kotlin.native.ref.createCleaner

internal actual class Cleanup actual constructor(
    owner: Any,
    release: DescriptorRelease,
) {

    @Suppress("unused")
    private val cleaner = createCleaner(release) { held -> held.release() }
}
