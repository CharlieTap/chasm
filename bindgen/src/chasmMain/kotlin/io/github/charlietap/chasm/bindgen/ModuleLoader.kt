package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store

internal expect suspend fun loadModule(
    binary: ByteArray,
    stacktraces: Boolean,
): Module

internal expect fun moduleStore(
    module: Module,
    stacktraces: Boolean,
): Store
