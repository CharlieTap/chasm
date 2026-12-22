package io.github.charlietap.chasm.system1.internal

import java.lang.ref.Cleaner

private val cleaner = Cleaner.create()

internal actual class Cleanup actual constructor(
    owner: Any,
    release: DescriptorRelease,
) {

    init {
        val _ = cleaner.register(owner, ReleaseAction(release))
    }
}
