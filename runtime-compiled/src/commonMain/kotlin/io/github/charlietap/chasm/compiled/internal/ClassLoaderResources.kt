package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.declarations.DataReader
import io.github.charlietap.chasm.declarations.DataSource
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.InputStream
import java.net.URI
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap

internal class ClassLoaderResources(
    private val loader: ClassLoader?,
    private val mapper: StoredEntryMapper,
) : ModuleResources {

    private val sources = ConcurrentHashMap<String, ResourceDataSource>()

    override fun length(path: String): Long? {
        return source(path)?.length()
    }

    override fun open(path: String): InputStream? {
        return loader?.getResourceAsStream(path)
    }

    override fun data(path: String): DataSource? {
        return source(path)
    }

    private fun source(path: String): ResourceDataSource? {

        sources[path]?.let { source -> return source }

        val content = content(path) ?: return null

        return sources.getOrPut(path) { ResourceDataSource(path, content) }
    }

    private fun content(path: String): ResourceContent? {

        val mapped = mapped(path)
        if (mapped != null) {
            return ResourceContent.Mapped(mapped)
        }

        val stream = loader?.getResourceAsStream(path) ?: return null
        val bytes = stream.use { opened -> opened.readBytes() }

        return ResourceContent.Loaded(bytes)
    }

    @Suppress("TooGenericExceptionCaught", "SwallowedException")
    private fun mapped(path: String): ByteBuffer? {
        return try {
            val url = loader?.getResource(path)
            when (url?.protocol) {
                "file" -> mapper.mapFile(File(url.toURI()))
                "jar" -> jarEntry(url.path)
                else -> null
            }
        } catch (_: Exception) {
            null
        }
    }

    private fun jarEntry(spec: String): ByteBuffer? {

        val separator = spec.indexOf("!/")
        val archive = URI(spec.substring(0, separator))
        val entry = spec.substring(separator + 2)
        if (archive.scheme != "file" || "!/" in entry) {
            return null
        }

        return mapper.mapEntry(File(archive), percentDecoded(entry))
    }
}

private class ResourceDataSource(
    private val path: String,
    private val content: ResourceContent,
) : DataSource {

    fun length(): Long {
        return content.length
    }

    override fun open(): DataReader {
        return content.reader(path)
    }
}

private fun percentDecoded(
    text: String,
): ByteArray {
    val bytes = ByteArrayOutputStream()
    var index = 0
    while (index < text.length) {
        val char = text[index]
        if (char == '%' && index + 2 < text.length) {
            bytes.write(text.substring(index + 1, index + 3).toInt(16))
            index += 3
        } else {
            bytes.write(char.toString().toByteArray(Charsets.UTF_8))
            index++
        }
    }
    return bytes.toByteArray()
}
