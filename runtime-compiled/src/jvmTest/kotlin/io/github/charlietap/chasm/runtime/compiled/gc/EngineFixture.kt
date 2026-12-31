package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.embedding.engine.Engine
import java.lang.reflect.Proxy

fun fakeEngine(): Engine {
    return Proxy.newProxyInstance(Engine::class.java.classLoader, arrayOf(Engine::class.java)) { _, method, _ ->
        throw UnsupportedOperationException("${method.name} is not used by these tests")
    } as Engine
}

internal fun describedRtt(
    id: Int,
    layout: StorageLayout,
): Rtt {
    return Rtt(id, fakeEngine(), null).apply { description = FakeTypeDescription(layout) }
}

private class FakeTypeDescription(
    override val layout: StorageLayout,
) : TypeDescription {

    override val key: String
        get() = error("the test needs no type key")
}
