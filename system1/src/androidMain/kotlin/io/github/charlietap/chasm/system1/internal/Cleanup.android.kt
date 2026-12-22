package io.github.charlietap.chasm.system1.internal

import android.os.Build

private val referenceQueueCleaner = ReferenceQueueCleaner()

internal actual class Cleanup actual constructor(
    owner: Any,
    release: DescriptorRelease,
) {

    init {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerWithPlatformCleaner(owner, release)
        } else {
            referenceQueueCleaner.register(owner, release)
        }
    }
}
