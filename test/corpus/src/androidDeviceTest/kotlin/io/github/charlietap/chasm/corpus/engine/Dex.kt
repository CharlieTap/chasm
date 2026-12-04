package io.github.charlietap.chasm.corpus.engine

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.compiled.store as compiledStore

class Dex(
    private val artifacts: DexArtifacts,
) : Engine {

    override fun name(): String {
        return COMPILED
    }

    override suspend fun module(
        bytes: ByteArray,
        config: RuntimeConfig,
        stages: EngineStages,
    ): Module {
        return artifacts.module(bytes, config, stages)
    }

    override fun store(
        module: Module,
        config: RuntimeConfig,
    ): Store {
        return compiledStore(module)
    }
}
