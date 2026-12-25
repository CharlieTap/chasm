package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module
import java.nio.channels.FileChannel
import java.util.jar.JarFile

internal data class OpenedInput(
    val loader: ClassLoader,
    val resources: ModuleResources,
    val jar: JarFile? = null,
    val archive: FileChannel? = null,
)

internal class LoadedModules(
    private val parent: ParentClasses,
    private val code: RuntimeLoadedCode,
    private val reader: CompiledModuleReader,
) {

    fun shadowed(className: String): ChasmResult.Error<CompiledModuleError.Malformed>? {

        if (!parent.defines(className)) {
            return null
        }

        return malformed("$className is already defined by the runtime's class loader")
    }

    fun module(
        opened: OpenedInput,
        className: String,
    ): ChasmResult<Module, CompiledModuleError> {

        val result = load(opened, className)
        if (result is ChasmResult.Error) {
            opened.jar?.close()
            opened.archive?.close()
        }

        return result
    }

    private fun load(
        opened: OpenedInput,
        className: String,
    ): ChasmResult<Module, CompiledModuleError> {

        val entry = when (val resolved = code.entry(opened.loader, className)) {
            is ChasmResult.Success -> resolved.result
            is ChasmResult.Error -> return resolved
        }
        if (entry.classLoader !== opened.loader) {
            return malformed("$className is already defined by the runtime's class loader")
        }

        val compiled = when (val loaded = code.compiled(entry)) {
            is ChasmResult.Success -> loaded.result
            is ChasmResult.Error -> return loaded
        }
        if (compiled.javaClass.classLoader !== opened.loader) {
            return malformed("$className was not defined by the input")
        }

        return reader.read(compiled, opened.resources, artifact = opened.loader)
    }
}
