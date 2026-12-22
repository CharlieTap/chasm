package io.github.charlietap.chasm.system1.internal

import android.annotation.TargetApi
import android.os.Build
import java.lang.ref.Cleaner

@TargetApi(Build.VERSION_CODES.TIRAMISU)
private val cleaner = Cleaner.create()

@TargetApi(Build.VERSION_CODES.TIRAMISU)
internal fun registerWithPlatformCleaner(
    owner: Any,
    release: DescriptorRelease,
) {
    val _ = cleaner.register(owner, ReleaseAction(release))
}
