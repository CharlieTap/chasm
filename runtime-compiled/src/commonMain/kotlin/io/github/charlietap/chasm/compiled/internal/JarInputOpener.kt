package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.embedding.error.ModuleError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.jar.JarFile

internal class JarInputOpener(
    private val keys: FileKeyReader,
    private val mapper: StoredEntryMapper,
) {

    fun open(
        path: Path,
        loader: (JarFile) -> ClassLoader,
    ): ChasmResult<OpenedInput, ModuleError> {

        val generation = try {
            keys.key(path)
        } catch (_: IOException) {
            return malformed("$path cannot be read")
        }
        if (generation == null) {
            return malformed("the jar at $path has no file identity to detect its replacement")
        }

        val jar = try {
            JarFile(path.toFile())
        } catch (_: IOException) {
            return malformed("$path cannot be read")
        }
        val archive = try {
            FileChannel.open(path, StandardOpenOption.READ)
        } catch (_: IOException) {
            jar.close()
            return malformed("$path cannot be read")
        }
        val classLoader = loader(jar)

        val replaced = try {
            keys.key(path) != generation
        } catch (_: IOException) {
            true
        }
        if (replaced) {
            jar.close()
            archive.close()
            return malformed("the jar at $path was replaced while it was opened")
        }

        val resources = JarResources(jar, archive, mapper)

        return ChasmResult.Success(OpenedInput(classLoader, resources, jar, archive))
    }
}
