package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.declarations.DataSource
import java.io.InputStream
import java.nio.channels.FileChannel
import java.util.concurrent.ConcurrentHashMap
import java.util.jar.JarFile

internal class JarResources(
    private val jar: JarFile,
    private val archive: FileChannel,
    private val mapper: StoredEntryMapper,
) : ModuleResources {

    private val sources = ConcurrentHashMap<String, JarEntryDataSource>()

    override fun length(path: String): Long? {
        return jar.getJarEntry(path)?.size
    }

    override fun open(path: String): InputStream? {
        return jar.getJarEntry(path)?.let(jar::getInputStream)
    }

    override fun data(path: String): DataSource? {

        val entry = jar.getJarEntry(path) ?: return null

        return sources.getOrPut(path) { JarEntryDataSource(jar, archive, entry, mapper) }
    }
}
