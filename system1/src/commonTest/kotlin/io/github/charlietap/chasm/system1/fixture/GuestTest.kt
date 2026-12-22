package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.system1.Wasi
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.wasi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.TestResult
import kotlinx.coroutines.test.runTest

internal class Guest(
    val engine: TestEngine,
    val wasi: Wasi,
    val instance: Instance,
)

internal fun guestTest(
    bytes: ByteArray,
    config: () -> WasiConfig = { WasiConfig() },
    runtimeConfig: RuntimeConfig = RuntimeConfig(),
    test: suspend CoroutineScope.(guest: Guest) -> Unit,
): TestResult {
    return runTest {
        for (engine in engines) {
            test(guest(engine, bytes, config(), runtimeConfig))
        }
    }
}

internal suspend fun guest(
    engine: TestEngine,
    bytes: ByteArray,
    config: WasiConfig = WasiConfig(),
    runtimeConfig: RuntimeConfig = RuntimeConfig(),
): Guest {

    val module = engine.module(bytes, runtimeConfig)
    val store = engine.store(module, runtimeConfig)
    val wasi = wasi(store, config).expect("wasi")
    val instance = instance(store, module, wasi.imports(module)).expect("instance on ${engine.name}")

    return Guest(engine, wasi, instance)
}
