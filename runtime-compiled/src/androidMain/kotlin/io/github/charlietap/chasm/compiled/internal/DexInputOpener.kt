package io.github.charlietap.chasm.compiled.internal

import dalvik.system.InMemoryDexClassLoader
import dalvik.system.PathClassLoader
import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.compiled.DexInput
import io.github.charlietap.chasm.compiled.DirectoryDexInput
import io.github.charlietap.chasm.compiled.JarDexInput
import io.github.charlietap.chasm.compiled.MemoryDexInput
import io.github.charlietap.chasm.compiled.format.dexFileName
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import java.io.File
import java.nio.ByteBuffer
import java.nio.file.Path

internal class DexInputOpener(
    private val parent: ClassLoader,
    private val sdk: Int,
    private val jars: JarInputOpener,
) {

    fun open(input: DexInput): ChasmResult<OpenedInput, CompiledModuleError> {
        return when (input) {
            is MemoryDexInput -> ChasmResult.Success(memory(input))
            is DirectoryDexInput -> directory(input.path)
            is JarDexInput -> jar(input.path)
        }
    }

    private fun memory(input: MemoryDexInput): OpenedInput {

        val buffers = Array(input.dexFiles.size) { index -> ByteBuffer.wrap(input.dexFiles[index]) }

        return OpenedInput(InMemoryDexClassLoader(buffers, parent), MemoryResources(input.resources))
    }

    private fun directory(path: Path): ChasmResult<OpenedInput, CompiledModuleError> {

        val directory = path.toFile()
        if (!directory.isDirectory || !directory.canRead()) {
            return unreadable("$path cannot be read")
        }

        val files = dexFiles(directory)
        if (files.isEmpty()) {
            return malformed("$path holds no ${dexFileName(0)}")
        }
        val unreadable = files.firstOrNull { file -> !file.canRead() }
        if (unreadable != null) {
            return unreadable("$unreadable cannot be read")
        }

        val writable = writable(files)
        if (writable != null) {
            return unreadable(writableMessage(writable))
        }

        val loader = PathClassLoader(files.joinToString(File.pathSeparator) { file -> file.path }, parent)

        return ChasmResult.Success(OpenedInput(loader, DirectoryResources(path)))
    }

    private fun dexFiles(directory: File): List<File> {

        val files = ArrayList<File>()

        while (true) {
            val file = File(directory, dexFileName(files.size))
            if (!file.isFile) {
                return files
            }
            files += file
        }
    }

    private fun jar(path: Path): ChasmResult<OpenedInput, CompiledModuleError> {

        val file = path.toFile()
        if (!file.canRead()) {
            return unreadable("$path cannot be read")
        }
        val writable = writable(listOf(file))
        if (writable != null) {
            return unreadable(writableMessage(writable))
        }

        return jars.open(path) { _ -> PathClassLoader(file.path, parent) }
    }

    private fun writable(files: List<File>): File? {
        return if (sdk >= READ_ONLY_DEX_SDK) {
            files.firstOrNull { file -> file.canWrite() }
        } else {
            null
        }
    }

    private fun writableMessage(file: File): String {
        return "$file is writable; Android 14 and later load DEX only from read-only files"
    }

    private companion object {
        const val READ_ONLY_DEX_SDK = 34
    }
}
