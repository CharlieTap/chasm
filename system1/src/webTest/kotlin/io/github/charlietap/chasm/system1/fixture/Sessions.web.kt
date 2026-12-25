package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.wasi.internal.CallerMemory
import io.github.charlietap.chasm.wasi.internal.JsBuffer
import io.github.charlietap.chasm.wasi.internal.MemoryRefresher
import io.github.charlietap.chasm.wasi.internal.descriptor.Writable
import kotlin.js.js

internal actual fun callerMemory(pages: ULong): CallerMemory {

    val memory = CallerMemory()
    MemoryRefresher(memory).refresh(newMemoryBuffer(pages.toInt()))

    return memory
}

internal fun Writable.writeText(text: String) {

    val session = sessionInCall()
    session.writeVector(0, 64, session.writeText(64, text))

    val _ = session.loadVectors(0, 1)
    val _ = write(session.memory, session.vectors)
}

private fun newMemoryBuffer(pages: Int): JsBuffer = js("new WebAssembly.Memory({ initial: pages }).buffer")
