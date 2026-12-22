package io.github.charlietap.chasm.corpus.imports

import io.github.charlietap.chasm.corpus.wasi.CorpusWasi
import io.github.charlietap.chasm.embedding.shapes.Global
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Memory

internal data class ImportResolution(
    val imports: List<Import>,
    val memories: MutableMap<String, Memory>,
    val globals: Map<String, Global>,
    val wasi: CorpusWasi?,
    val captures: Map<String, ImportCapture>,
)
