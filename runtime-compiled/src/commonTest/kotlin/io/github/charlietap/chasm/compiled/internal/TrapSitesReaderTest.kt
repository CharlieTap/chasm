package io.github.charlietap.chasm.compiled.internal

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import io.github.charlietap.chasm.declarations.DataSource
import java.io.IOException
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TrapSitesReaderTest {

    private val reader = TrapSitesReader()

    private val empty = MemoryResources(emptyMap())

    private val sites = trapSitesResource(ROOT)

    @Test
    fun `a traced module without a sites resource is malformed`() {

        val result = reader.read(empty, ROOT, stacktraces = true)

        assertEquals(Err("resource $sites is missing"), result)
    }

    @Test
    fun `a traced module with its sites resource passes`() {

        val resources = MemoryResources(mapOf(sites to ByteArray(4)))

        val result = reader.read(resources, ROOT, stacktraces = true)

        assertTrue(result.isOk, result.toString())
    }

    @Test
    fun `an untraced module needs no sites resource`() {

        val result = reader.read(empty, ROOT, stacktraces = false)

        assertEquals(Ok(null), result)
    }

    @Test
    fun `a sites resource that cannot be opened is malformed`() {

        val result = reader.read(UnopenableResources(), ROOT, stacktraces = true)

        assertEquals(Err("resource $sites cannot be read"), result)
    }

    @Test
    fun `a sites resource whose stream fails is malformed`() {

        val result = reader.read(UnreadableResources(), ROOT, stacktraces = true)

        assertEquals(Err("resource $sites cannot be read"), result)
    }

    private class UnopenableResources : ModuleResources {

        override fun length(path: String): Long? {
            throw IOException("$path cannot be read")
        }

        override fun open(path: String): InputStream? {
            throw IOException("$path cannot be read")
        }

        override fun data(path: String): DataSource? {
            return DataSource { throw IOException("$path cannot be read") }
        }
    }

    private class UnreadableResources : ModuleResources {

        override fun length(path: String): Long? {
            return null
        }

        override fun open(path: String): InputStream? {
            return UnreadableStream()
        }

        override fun data(path: String): DataSource? {
            return null
        }
    }

    private class UnreadableStream : InputStream() {

        override fun read(): Int {
            throw IOException("the stream cannot be read")
        }
    }

    private companion object {
        const val ROOT = "chasm/compiled/checked/Module"
    }
}
