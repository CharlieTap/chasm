package io.github.charlietap.chasm.corpus.engine

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store

interface Engine {

    fun name(): String

    suspend fun module(
        bytes: ByteArray,
        config: RuntimeConfig,
        stages: EngineStages,
    ): Module

    fun store(
        module: Module,
        config: RuntimeConfig,
    ): Store
}
