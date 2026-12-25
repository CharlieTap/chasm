package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.embedding.error.InvocationError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlin.coroutines.CoroutineContext

public fun Wasi.imports(
    store: Store,
    module: Module,
): List<Import> {
    return binding.imports(store, module)
}

public suspend fun Wasi.start(
    store: Store,
    instance: Instance,
    context: CoroutineContext = Dispatchers.IO,
): ChasmResult<Int, InvocationError> {
    return binding.start(store, instance, context)
}
