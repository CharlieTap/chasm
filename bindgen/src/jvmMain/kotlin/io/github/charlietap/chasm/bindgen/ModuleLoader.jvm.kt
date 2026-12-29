package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.compiled.ClassInput
import io.github.charlietap.chasm.compiled.module
import io.github.charlietap.chasm.compiled.store
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.jvm.ClassOutput
import io.github.charlietap.chasm.jvm.CompileConfig
import io.github.charlietap.chasm.jvm.CompileError
import io.github.charlietap.chasm.jvm.compile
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
        val config = CompileConfig("io.github.charlietap.chasm.bindgen.generated.M$hash", runtime = RuntimeConfig(stacktraces = stacktraces))

        return cachedModule(jar, config) ?: compiledModule(binary, jar, config)
    }

    private fun cachedModule(
        jar: Path,
        config: CompileConfig,
    ): Module? {
        return when (val loaded = module(ClassInput.jar(jar), config.className)) {
            is ChasmResult.Success -> loaded.result
            is ChasmResult.Error -> null
        }
    }

    private suspend fun compiledModule(
        binary: ByteArray,
        jar: Path,
        config: CompileConfig,
    ): Module {

        val written = compile(binary, ClassOutput.jar(jar), config)
        if (written is ChasmResult.Error && written.error !is CompileError.OutputFailed) {
            throw compileFailure(written.error)
        }

        return cachedModule(jar, config) ?: uncachedModule(binary, config)
    }

    private suspend fun uncachedModule(
        binary: ByteArray,
        config: CompileConfig,
    ): Module {

        val output = ClassOutput.memory()
        val compiled = compile(binary, output, config)
        if (compiled is ChasmResult.Error) {
            throw compileFailure(compiled.error)
        }

        return module(ClassInput.memory(output.classFiles, output.resources), config.className).expect("Failed to load compiled module")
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

    val home = Path.of(System.getProperty("user.home"))
    val system = System.getProperty("os.name").lowercase()
    val caches = when {
        system.startsWith("mac") -> home.resolve("Library/Caches")
        system.startsWith("windows") -> environmentPath("LOCALAPPDATA") ?: home.resolve("AppData/Local")
        else -> environmentPath("XDG_CACHE_HOME") ?: home.resolve(".cache")
    }

    return caches.resolve("chasm")
}

private fun environmentPath(name: String): Path? {
    return System.getenv(name)?.takeIf { path -> path.isNotEmpty() }?.let { path -> Path.of(path) }
}
