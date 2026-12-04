package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.declarations.DataReader
import io.github.charlietap.chasm.declarations.DataSource
import java.nio.channels.FileChannel
import java.util.jar.JarEntry
import java.util.jar.JarFile

internal class JarEntryDataSource(
    private val jar: JarFile,
    private val archive: FileChannel,
    private val entry: JarEntry,
    private val mapper: StoredEntryMapper,
) : DataSource {

    private val content: ResourceContent by lazy { content() }

    override fun open(): DataReader {
        return content.reader(entry.name)
    }

    private fun content(): ResourceContent {

        val mapped = mapper.mapEntry(archive, entry.name.toByteArray(Charsets.UTF_8))
        if (mapped != null) {
            return ResourceContent.Mapped(mapped)
        }

        val bytes = jar.getInputStream(entry).use { stream -> stream.readBytes() }

        return ResourceContent.Loaded(bytes)
    }
}
