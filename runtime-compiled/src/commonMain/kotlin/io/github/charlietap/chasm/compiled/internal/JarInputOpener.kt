package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import java.io.IOException
import java.nio.channels.FileChannel
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.jar.JarFile
import java.util.zip.ZipException

internal class JarInputOpener(
    private val keys: FileKeyReader,
    private val mapper: StoredEntryMapper,
) {

    fun open(
        path: Path,
        loader: (JarFile) -> ClassLoader,
    ): ChasmResult<OpenedInput, CompiledModuleError> {

        val generation = try {
            keys.key(path)
        } catch (_: IOException) {
            return unreadable("$path cannot be read")
        }
        if (generation == null) {
            return unreadable("the jar at $path has no file identity to detect its replacement")
        }

        val jar = try {
            JarFile(path.toFile())
        } catch (_: ZipException) {
            return malformed("$path is not a jar")
        } catch (_: IOException) {
            return unreadable("$path cannot be read")
        }
        val archive = try {
            FileChannel.open(path, StandardOpenOption.READ)
        } catch (_: IOException) {
            jar.close()
            return unreadable("$path cannot be read")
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
            return unreadable("the jar at $path was replaced while it was opened")
        }

        val resources = JarResources(jar, archive, mapper)

        return ChasmResult.Success(OpenedInput(classLoader, resources, jar, archive))
    }
}
