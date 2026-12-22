package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store

internal expect val engines: List<TestEngine>

internal interface TestEngine {

    val name: String

    suspend fun module(
        bytes: ByteArray,
        config: RuntimeConfig,
    ): Module

    fun store(
        module: Module,
        config: RuntimeConfig,
    ): Store
}
