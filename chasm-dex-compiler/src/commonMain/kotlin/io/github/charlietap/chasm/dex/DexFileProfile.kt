package io.github.charlietap.chasm.dex

internal class DexFileProfile(
    val key: String,
    val checksum: Int,
    val typeCount: Int,
    val methodCount: Int,
    val classIndexes: IntArray,
    val methodIndexes: IntArray,
)
