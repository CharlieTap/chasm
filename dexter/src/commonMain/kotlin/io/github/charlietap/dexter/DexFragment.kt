package io.github.charlietap.dexter

import io.github.charlietap.dexter.internal.DetachedClasses
import io.github.charlietap.dexter.internal.DetachedPools
import io.github.charlietap.dexter.internal.code.DetachedCode

public class DexFragment internal constructor(
    internal val pools: DetachedPools,
    internal val classes: DetachedClasses,
    internal val code: DetachedCode,
)
