package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.compiled.DexInput
import io.github.charlietap.chasm.compiled.module
import io.github.charlietap.chasm.compiled.store
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.dex.CompileConfig
import io.github.charlietap.chasm.dex.CompileError
import io.github.charlietap.chasm.dex.DexOutput
import io.github.charlietap.chasm.dex.compile
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import java.io.File
import java.nio.file.Path
import java.security.MessageDigest

internal actual suspend fun loadModule(
    binary: ByteArray,
    stacktraces: Boolean,
): Module {
    return ModuleCache(cacheDirectory()).load(binary, stacktraces)
}

internal actual fun moduleStore(
    module: Module,
    stacktraces: Boolean,
): Store {
    return store(module)
}

internal class ModuleCache(
    private val directory: Path,
) {

    suspend fun load(
        binary: ByteArray,
        stacktraces: Boolean,
    ): Module {

        val hash = MessageDigest.getInstance("SHA-256").digest(binary).toHexString()
        val name = if (stacktraces) "$hash-stacktraces" else hash
        val jar = directory.resolve(BuildConfig.CHASM_VERSION).resolve("$name.jar")
        val config = CompileConfig("io.github.charlietap.chasm.bindgen.generated.M$hash", RuntimeConfig(stacktraces = stacktraces))

        return cachedModule(jar, config) ?: compiledModule(binary, jar, config)
    }

    private fun cachedModule(
        jar: Path,
        config: CompileConfig,
    ): Module? {
        return when (val loaded = module(DexInput.jar(jar), config.className)) {
            is ChasmResult.Success -> loaded.result
            is ChasmResult.Error -> null
        }
    }

    private suspend fun compiledModule(
        binary: ByteArray,
        jar: Path,
        config: CompileConfig,
    ): Module {

        val written = compile(binary, DexOutput.jar(jar), config)
        if (written is ChasmResult.Error && written.error !is CompileError.OutputFailed) {
            throw compileFailure(written.error)
        }

        return cachedModule(jar, config) ?: uncachedModule(binary, config)
    }

    private suspend fun uncachedModule(
        binary: ByteArray,
        config: CompileConfig,
    ): Module {

        val output = DexOutput.memory()
        val compiled = compile(binary, output, config.copy(baselineProfile = false))
        if (compiled is ChasmResult.Error) {
            throw compileFailure(compiled.error)
        }

        return module(DexInput.memory(output.dexFiles, output.resources), config.className).expect("Failed to load compiled module")
    }
}

private fun compileFailure(error: CompileError): IllegalStateException {
    return when (error) {
        is CompileError.Unreadable,
        is CompileError.Malformed,
        is CompileError.Invalid,
        -> IllegalStateException("Failed to decode binary: $error")
        else -> IllegalStateException("Failed to compile module: $error")
    }
}

private fun cacheDirectory(): Path {
    return File(checkNotNull(System.getProperty("java.io.tmpdir"))).resolveSibling("code_cache").resolve("chasm").toPath()
}
