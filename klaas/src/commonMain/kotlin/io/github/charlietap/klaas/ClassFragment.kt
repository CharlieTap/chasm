package io.github.charlietap.klaas

import io.github.charlietap.klaas.internal.DetachedPool

public class ClassFragment internal constructor(
    internal val pool: DetachedPool,
    internal val fields: ByteArray,
    internal val fieldCount: Int,
    internal val fieldSites: IntArray,
    internal val methods: ByteArray,
    internal val methodCount: Int,
    internal val methodSites: IntArray,
)
