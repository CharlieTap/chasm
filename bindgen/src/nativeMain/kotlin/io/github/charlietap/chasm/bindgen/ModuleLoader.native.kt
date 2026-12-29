package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.store

internal actual suspend fun loadModule(
    binary: ByteArray,
    stacktraces: Boolean,
): Module {
    return module(binary).expect("Failed to decode binary")
}

internal actual fun moduleStore(
    module: Module,
    stacktraces: Boolean,
): Store {
    return store(RuntimeConfig(stacktraces = stacktraces))
}
