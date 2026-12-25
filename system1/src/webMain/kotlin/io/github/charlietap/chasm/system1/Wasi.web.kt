package io.github.charlietap.chasm.system1

import kotlin.js.JsAny

public fun Wasi.imports(instance: () -> JsAny): JsAny {
    return binding.imports(instance)
}

public suspend fun Wasi.start(instance: JsAny): WasiResult<Int, StartError> {
    return binding.start(instance)
}
