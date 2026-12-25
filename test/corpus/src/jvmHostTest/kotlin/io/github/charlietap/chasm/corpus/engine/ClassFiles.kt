package io.github.charlietap.chasm.corpus.engine

import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.jvm.ClassOutput
import io.github.charlietap.chasm.jvm.CompileConfig
import io.github.charlietap.chasm.jvm.CompileTarget
import io.github.charlietap.chasm.jvm.MemoryClassOutput
import io.github.charlietap.chasm.jvm.compile
import java.util.concurrent.atomic.AtomicInteger
import io.github.charlietap.chasm.compiled.store as compiledStore

class ClassFiles : Engine {

    override fun name(): String {
        return COMPILED
    }

    override suspend fun module(
        bytes: ByteArray,
        config: RuntimeConfig,
        stages: EngineStages,
    ): Module {

        val output = ClassOutput.memory()
        val compileConfig = CompileConfig("$PACKAGE_NAME.Module${moduleCount.incrementAndGet()}", compileTarget, config)
        val compiled = stages.compile { compile(bytes, output, compileConfig) }.expect("the module compiles to class files")

        return loadClassFiles(output, compiled.config.className, stages).expect("the compiled module loads")
    }

    override fun store(
        module: Module,
        config: RuntimeConfig,
    ): Store {
        return compiledStore(module)
    }

    private companion object {
        const val PACKAGE_NAME = "io.github.charlietap.chasm.corpus.classfiles"
        val moduleCount = AtomicInteger()
    }
}

internal expect val compileTarget: CompileTarget

internal expect fun loadClassFiles(
    output: MemoryClassOutput,
    className: String,
    stages: EngineStages,
): ChasmResult<Module, CompiledModuleError>
