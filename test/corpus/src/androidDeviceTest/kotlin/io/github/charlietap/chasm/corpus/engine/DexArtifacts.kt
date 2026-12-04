package io.github.charlietap.chasm.corpus.engine

import io.github.charlietap.chasm.compiled.DexInput
import io.github.charlietap.chasm.compiled.module
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.dex.CompileConfig
import io.github.charlietap.chasm.dex.DexOutput
import io.github.charlietap.chasm.dex.compile
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.expect
import java.io.File
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger

interface DexArtifacts {

    suspend fun module(
        bytes: ByteArray,
        config: RuntimeConfig,
        stages: EngineStages,
    ): Module
}

class MemoryDexArtifacts(
    private val moduleCount: AtomicInteger,
) : DexArtifacts {

    override suspend fun module(
        bytes: ByteArray,
        config: RuntimeConfig,
        stages: EngineStages,
    ): Module {

        val compileConfig = CompileConfig("$PACKAGE_NAME.Module${moduleCount.incrementAndGet()}", config)
        val output = DexOutput.memory()
        val compiled = stages.compile { compile(bytes, output, compileConfig) }.expect("the module compiles to DEX")
        val input = stages.input { DexInput.memory(output.dexFiles, output.resources) }

        return stages.load { module(input, compiled.config.className) }.expect("the compiled module loads")
    }
}

class JarDexArtifacts(
    private val directory: File,
    private val moduleCount: AtomicInteger,
) : DexArtifacts {

    override suspend fun module(
        bytes: ByteArray,
        config: RuntimeConfig,
        stages: EngineStages,
    ): Module {

        val compileConfig = CompileConfig("$PACKAGE_NAME.Module${moduleCount.incrementAndGet()}", config)
        val jar = File(directory, "${compileConfig.className}.jar").toPath()
        val compiled = stages.compile { compile(bytes, DexOutput.jar(jar), compileConfig) }.expect("the module compiles to DEX")
        val input = stages.input { DexInput.jar(jar) }

        return stages.load { module(input, compiled.config.className) }.expect("the compiled module loads")
    }
}

class FixedJarDexArtifacts(
    private val jar: Path,
    private val className: String,
) : DexArtifacts {

    override suspend fun module(
        bytes: ByteArray,
        config: RuntimeConfig,
        stages: EngineStages,
    ): Module {

        val input = stages.input { DexInput.jar(jar) }

        return stages.load { module(input, className) }.expect("the fixed jar loads")
    }
}

private const val PACKAGE_NAME = "io.github.charlietap.chasm.corpus.dex"
