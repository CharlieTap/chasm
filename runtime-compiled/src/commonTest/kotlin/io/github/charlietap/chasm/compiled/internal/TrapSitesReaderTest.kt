package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.compiled.assertRejected
import io.github.charlietap.chasm.compiled.format.TrapSitesEncoder
import io.github.charlietap.chasm.compiled.format.TrapSitesOpener
import io.github.charlietap.chasm.compiled.format.TrapSitesStamper
import io.github.charlietap.chasm.compiled.format.trapSitesResource
import io.github.charlietap.chasm.declarations.DataSource
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.runtime.diagnostic.FunctionTrapSites
import io.github.charlietap.chasm.runtime.diagnostic.SiteAccess
import java.io.IOException
import java.io.InputStream
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertSame

class TrapSitesReaderTest {

    private val reader = TrapSitesReader(TrapSitesStamper(), TrapSitesOpener())

    private val empty = MemoryResources(emptyMap())

    private val sites = trapSitesResource(ROOT)

    @Test
    fun `a traced module without a sites resource is malformed`() {

        val result = reader.read(empty, ROOT, FakeCompiledModule(), stacktraces = true)

        assertRejected<CompiledModuleError.Malformed>("resource $sites is missing", result)
    }

    @Test
    fun `a traced module with its stamped sites resource passes`() {

        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10))))
        val resources = MemoryResources(mapOf(sites to bytes))

        val result = reader.read(resources, ROOT, FakeCompiledModule(trapSitesStamp = TrapSitesStamper().stamp(bytes)), stacktraces = true)

        assertIs<ChasmResult.Success<*>>(result)
    }

    @Test
    fun `a sites resource with another stamp is malformed`() {

        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10))))
        val resources = MemoryResources(mapOf(sites to bytes))

        val result = reader.read(resources, ROOT, FakeCompiledModule(trapSitesStamp = TrapSitesStamper().stamp(bytes) + 1), stacktraces = true)

        assertRejected<CompiledModuleError.Malformed>("resource $sites is not this module's trap site table", result)
    }

    @Test
    fun `a stamped sites resource that is not a trap site table is malformed`() {

        val bytes = ByteArray(4)
        val resources = MemoryResources(mapOf(sites to bytes))

        val result = reader.read(resources, ROOT, FakeCompiledModule(trapSitesStamp = TrapSitesStamper().stamp(bytes)), stacktraces = true)

        assertRejected<CompiledModuleError.Malformed>("resource $sites is not a trap site table", result)
    }

    @Test
    fun `an untraced module needs no sites resource`() {

        val result = reader.read(empty, ROOT, FakeCompiledModule(), stacktraces = false)

        assertEquals(ChasmResult.Success(null), result)
    }

    @Test
    fun `a sites resource that cannot be opened is unreadable`() {

        val result = reader.read(UnopenableResources(), ROOT, FakeCompiledModule(), stacktraces = true)

        assertRejected<CompiledModuleError.Unreadable>("resource $sites cannot be read", result)
    }

    @Test
    fun `a sites resource whose stream fails is unreadable`() {

        val result = reader.read(UnreadableResources(), ROOT, FakeCompiledModule(), stacktraces = true)

        assertRejected<CompiledModuleError.Unreadable>("resource $sites cannot be read", result)
    }

    @Test
    fun `a whole function round trips`() {

        val bytes = TrapSitesEncoder().encode(2, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10, 0x14, 0x12), intArrayOf(0, 0x20003, 0))))

        val function = checkNotNull(checkNotNull(TrapSitesOpener().open(bytes)).function(2))

        assertContentEquals(IntArray(0), function.chunkStarts)
        assertEquals(listOf(0x10, 0x14, 0x12), (0 until function.size).map(function::offset))
        assertEquals(listOf(0, 0x20003, 0), (0 until function.size).map(function::packedMemories))
    }

    @Test
    fun `a split function round trips`() {

        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(intArrayOf(0, 2, 5), intArrayOf(0x40, 0x48, 0x44, 0x60, 0x58, 0x70))))

        val function = checkNotNull(checkNotNull(TrapSitesOpener().open(bytes)).function(0))

        assertContentEquals(intArrayOf(0, 2, 5), function.chunkStarts)
        assertEquals(listOf(0x40, 0x48, 0x44, 0x60, 0x58, 0x70), (0 until function.size).map(function::offset))
    }

    @Test
    fun `a function split into a single chunk round trips`() {

        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(intArrayOf(0), intArrayOf(0x30))))

        val function = checkNotNull(checkNotNull(TrapSitesOpener().open(bytes)).function(0))

        assertContentEquals(intArrayOf(0), function.chunkStarts)
        assertEquals(listOf(0x30), (0 until function.size).map(function::offset))
    }

    @Test
    fun `a function without sites decodes as empty`() {

        val bytes = TrapSitesEncoder().encode(1, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10)), FunctionTrapSites.EMPTY, FunctionTrapSites(IntArray(0), intArrayOf(0x20))))

        val sites = checkNotNull(TrapSitesOpener().open(bytes))

        assertSame(FunctionTrapSites.EMPTY, sites.function(2))
        assertEquals(0x10, checkNotNull(sites.function(1)).offset(0))
        assertEquals(0x20, checkNotNull(sites.function(3)).offset(0))
    }

    @Test
    fun `sites without a source round trip`() {

        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(IntArray(0), intArrayOf(-1, 0x10, -1))))

        val function = checkNotNull(checkNotNull(TrapSitesOpener().open(bytes)).function(0))

        assertEquals(listOf(-1, 0x10, -1), (0 until function.size).map(function::offset))
    }

    @Test
    fun `an access list round trips`() {

        val accesses = longArrayOf(0x1234_5678_9ABC_DEFL, -1L)
        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10, 0x14, 0x18, 0x1c), accessSites = intArrayOf(1, 3), accesses = accesses)))

        val function = checkNotNull(checkNotNull(TrapSitesOpener().open(bytes)).function(0))

        assertContentEquals(intArrayOf(1, 3), function.accessSites)
        assertContentEquals(accesses, function.accesses)
    }

    @Test
    fun `the access of a site reads back after a round trip`() {

        val access = SiteAccess(memory = 1, isWrite = true, width = 8, addend = 0x10)
        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10, 0x14, 0x18), accessSites = intArrayOf(2), accesses = longArrayOf(access.packed))))

        val function = checkNotNull(checkNotNull(TrapSitesOpener().open(bytes)).function(0))

        assertEquals(access, function.access(2))
        assertEquals(SiteAccess.NONE, function.access(1))
    }

    @Test
    fun `a truncated file does not open`() {

        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10, 0x14))))

        assertNull(TrapSitesOpener().open(bytes.copyOf(bytes.size - 1)))
    }

    @Test
    fun `a directory that decreases does not open`() {

        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10)), FunctionTrapSites(IntArray(0), intArrayOf(0x20))))
        bytes[19] = 0xFF.toByte()

        assertNull(TrapSitesOpener().open(bytes))
    }

    @Test
    fun `a directory that overruns the file does not open`() {

        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10))))
        bytes[10] = 0x7F

        assertNull(TrapSitesOpener().open(bytes))
    }

    @Test
    fun `a file with the previous magic does not open`() {

        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10))))
        bytes[3] = 0x31

        assertNull(TrapSitesOpener().open(bytes))
    }

    @Test
    fun `a function outside the defined range has no sites`() {

        val bytes = TrapSitesEncoder().encode(2, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10)), FunctionTrapSites(IntArray(0), intArrayOf(0x20))))

        val sites = checkNotNull(TrapSitesOpener().open(bytes))

        assertNull(sites.function(1))
        assertNull(sites.function(4))
    }

    @Test
    fun `a function decodes to the same instance every time`() {

        val bytes = TrapSitesEncoder().encode(0, listOf(FunctionTrapSites(IntArray(0), intArrayOf(0x10))))

        val sites = checkNotNull(TrapSitesOpener().open(bytes))

        assertSame(sites.function(0), sites.function(0))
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
