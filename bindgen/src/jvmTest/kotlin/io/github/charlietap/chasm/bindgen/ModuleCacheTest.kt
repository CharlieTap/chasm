package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.bindgen.fixture.numbersModule
import io.github.charlietap.chasm.bindgen.fixture.vectorModule
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import kotlin.io.path.fileSize
import kotlin.io.path.getLastModifiedTime
import kotlin.io.path.listDirectoryEntries
import kotlin.io.path.name
import kotlin.io.path.writeBytes
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class ModuleCacheTest {

    @Test
    fun `a second load reads the file the first one wrote`() = runTest {

        val directory = Files.createTempDirectory("bindgen")
        val _ = ModuleCache(directory).load(numbersModule(), stacktraces = false)
        val jar = directory.resolve(BuildConfig.CHASM_VERSION).listDirectoryEntries().single()
        val written = jar.getLastModifiedTime()
        val module = ModuleCache(directory).load(numbersModule(), stacktraces = false)

        assertEquals(listOf(jar), directory.resolve(BuildConfig.CHASM_VERSION).listDirectoryEntries())
        assertEquals(written, jar.getLastModifiedTime())
        assertTrue(module.exports.any { export -> export.name == "i32" })
    }

    @Test
    fun `stacktraces get their own file`() = runTest {

        val directory = Files.createTempDirectory("bindgen")
        val _ = ModuleCache(directory).load(numbersModule(), stacktraces = false)
        val _ = ModuleCache(directory).load(numbersModule(), stacktraces = true)
        val names = directory.resolve(BuildConfig.CHASM_VERSION).listDirectoryEntries().map { jar -> jar.name }

        assertEquals(2, names.size)
        assertEquals(1, names.count { name -> name.endsWith("-stacktraces.jar") })
    }

    @Test
    fun `a damaged file is written again`() = runTest {

        val directory = Files.createTempDirectory("bindgen")
        val _ = ModuleCache(directory).load(numbersModule(), stacktraces = false)
        val jar = directory.resolve(BuildConfig.CHASM_VERSION).listDirectoryEntries().single()
        jar.writeBytes(byteArrayOf(1, 2, 3))
        val module = ModuleCache(directory).load(numbersModule(), stacktraces = false)

        assertTrue(module.exports.any { export -> export.name == "i32" })
        assertNotEquals(3, jar.fileSize())
    }

    @Test
    fun `a folder that cannot be written falls back to memory`() = runTest {

        val file = Files.createTempFile("bindgen", ".blocked")
        val module = ModuleCache(file.resolve("cache")).load(numbersModule(), stacktraces = false)

        assertTrue(module.exports.any { export -> export.name == "i32" })
    }

    @Test
    fun `a module the compiler refuses fails to compile`() = runTest {

        val failure = assertFailsWith<IllegalStateException> {
            ModuleCache(Files.createTempDirectory("bindgen")).load(vectorModule(), stacktraces = false)
        }

        assertTrue(failure.message.orEmpty().startsWith("Failed to compile module"), failure.message)
    }
}
