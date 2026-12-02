package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
class FileLimits(
    val work: Long,
    val files: Int,
    val singleFileWork: Long,
)
