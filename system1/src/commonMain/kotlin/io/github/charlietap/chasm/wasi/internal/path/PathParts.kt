package io.github.charlietap.chasm.wasi.internal.path

internal fun pathParts(path: String): List<String> {
    return path.split('/').filter { part -> part.isNotEmpty() && part != "." }
}
