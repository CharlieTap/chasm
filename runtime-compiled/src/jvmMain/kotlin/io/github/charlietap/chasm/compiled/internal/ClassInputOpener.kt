package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.ClassInput
import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.compiled.DirectoryClassInput
import io.github.charlietap.chasm.compiled.JarClassInput
import io.github.charlietap.chasm.compiled.MemoryClassInput
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import java.nio.file.Files
import java.nio.file.Path

internal class ClassInputOpener(
    private val parent: ClassLoader,
    private val jars: JarInputOpener,
) {

    fun open(
        input: ClassInput,
        className: String,
    ): ChasmResult<OpenedInput, CompiledModuleError> {
        return when (input) {
            is MemoryClassInput -> opened(className, MemoryClassSource(input.classFiles), MemoryResources(input.resources))
            is DirectoryClassInput -> directory(input.path, className)
            is JarClassInput -> jar(input.path, className)
        }
    }

    private fun directory(
        path: Path,
        className: String,
    ): ChasmResult<OpenedInput, CompiledModuleError> {

        if (!Files.isDirectory(path) || !Files.isReadable(path)) {
            return unreadable("$path cannot be read")
        }

        return opened(className, DirectoryClassSource(path), DirectoryResources(path))
    }

    private fun jar(
        path: Path,
        className: String,
    ): ChasmResult<OpenedInput, CompiledModuleError> {
        return jars.open(path) { jar -> ArtifactClassLoader(className, JarClasses(jar), parent) }
    }

    private fun opened(
        className: String,
        classes: ClassSource,
        resources: ModuleResources,
    ): ChasmResult<OpenedInput, CompiledModuleError> {
        return ChasmResult.Success(OpenedInput(ArtifactClassLoader(className, classes, parent), resources))
    }
}
