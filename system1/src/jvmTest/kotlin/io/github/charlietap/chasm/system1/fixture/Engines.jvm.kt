package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.compiled.ClassInput
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.jvm.ClassOutput
import io.github.charlietap.chasm.jvm.CompileConfig
import io.github.charlietap.chasm.jvm.CompileTarget
import io.github.charlietap.chasm.jvm.compile
import java.util.concurrent.atomic.AtomicInteger

private val moduleCount = AtomicInteger()

internal actual val engines: List<TestEngine> = listOf(Interpreter(), ClassFiles())

internal class ClassFiles : TestEngine {

    override val name: String = "compiled"

    override suspend fun module(
        bytes: ByteArray,
        config: RuntimeConfig,
    ): Module {

        val output = ClassOutput.memory()
        val className = "io.github.charlietap.chasm.system1.compiled.Module${moduleCount.incrementAndGet()}"
        val compiled = compile(bytes, output, CompileConfig(className, CompileTarget.HOTSPOT, config)).expect("compile")

        return io.github.charlietap.chasm.compiled.module(
            ClassInput.memory(output.classFiles, output.resources),
            compiled.config.className,
        ).expect("module")
    }

    override fun store(
        module: Module,
        config: RuntimeConfig,
    ): Store {
        return io.github.charlietap.chasm.compiled.store(module)
    }
}
