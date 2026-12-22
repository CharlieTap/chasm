package io.github.charlietap.chasm.corpus.wasi

import kotlinx.io.files.Path
import kotlinx.io.files.SystemFileSystem
import kotlinx.io.files.SystemTemporaryDirectory
import kotlin.random.Random

internal class TemporaryDirectory {

    val path: Path = Path(SystemTemporaryDirectory, "chasm-corpus-${Random.nextLong().toULong()}").let { path ->
        SystemFileSystem.createDirectories(path, mustCreate = true)
        SystemFileSystem.resolve(path)
    }

    fun delete() {
        delete(path)
    }

    private fun delete(path: Path) {
        if (SystemFileSystem.metadataOrNull(path)?.isDirectory == true) {
            SystemFileSystem.list(path).forEach(::delete)
        }
        SystemFileSystem.delete(path, mustExist = false)
    }
}
