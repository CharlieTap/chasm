package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.module
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.store

internal class Interpreter : TestEngine {

    override val name: String = "interpreter"

    override suspend fun module(
        bytes: ByteArray,
        config: RuntimeConfig,
    ): Module {
        return module(bytes).expect("module")
    }

    override fun store(
        module: Module,
        config: RuntimeConfig,
    ): Store {
        return store(config)
    }
}
