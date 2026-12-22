package io.github.charlietap.chasm.corpus.wasi

import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.system1.Wasi

internal class CorpusWasi(
    private val wasi: Wasi,
    private val directories: List<TemporaryDirectory>,
    val stdout: CapturedOutput,
    val stderr: CapturedOutput,
) : AutoCloseable {

    val exitCode: Int?
        get() {
            return wasi.exitCode
        }

    fun imports(module: Module): List<Import> {
        return wasi.imports(module)
    }

    override fun close() {
        wasi.close()
        directories.forEach(TemporaryDirectory::delete)
    }
}
