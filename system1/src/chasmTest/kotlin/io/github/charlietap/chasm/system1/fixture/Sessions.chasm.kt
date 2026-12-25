package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.embedding.memory
import io.github.charlietap.chasm.embedding.store
import io.github.charlietap.chasm.fixture.type.limits
import io.github.charlietap.chasm.fixture.type.memoryType
import io.github.charlietap.chasm.wasi.internal.CallerMemory

internal actual fun callerMemory(pages: ULong): CallerMemory {
    return memory(store(), memoryType(limits = limits(pages)))
}
