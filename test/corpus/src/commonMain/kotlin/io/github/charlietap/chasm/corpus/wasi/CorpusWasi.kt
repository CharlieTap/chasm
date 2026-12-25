package io.github.charlietap.chasm.corpus.wasi

import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.system1.Wasi
import io.github.charlietap.chasm.system1.imports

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

    fun imports(
        store: Store,
        module: Module,
    ): List<Import> {
        return wasi.imports(store, module)
    }

    override fun close() {
        wasi.close()
        directories.forEach(TemporaryDirectory::delete)
    }
}
