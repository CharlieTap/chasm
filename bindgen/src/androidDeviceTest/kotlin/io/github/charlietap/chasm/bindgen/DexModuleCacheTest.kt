package io.github.charlietap.chasm.bindgen

import androidx.test.platform.app.InstrumentationRegistry
import io.github.charlietap.chasm.bindgen.fixture.numbersModule
import kotlinx.coroutines.test.runTest
import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

class DexModuleCacheTest {

    @Test
    fun modules_are_kept_in_the_code_cache_folder() = runTest {

        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val folder = File(context.codeCacheDir, "chasm/${BuildConfig.CHASM_VERSION}")
        folder.deleteRecursively()
        val _ = instantiate(numbersModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }
        val jar = folder.listFiles().orEmpty().single { file -> file.extension == "jar" }
        val written = jar.lastModified()
        val _ = instantiate(numbersModule(), emptyList(), wasiConfig = null, stacktraces = false) { created -> created }

        assertEquals(listOf(jar), folder.listFiles().orEmpty().filter { file -> file.extension == "jar" })
        assertEquals(written, jar.lastModified())
    }

    @Test
    fun a_damaged_file_is_written_again() = runTest {

        val directory = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "damaged")
        directory.deleteRecursively()
        val _ = ModuleCache(directory.toPath()).load(numbersModule(), stacktraces = false)
        val jar = File(directory, BuildConfig.CHASM_VERSION).listFiles().orEmpty().single { file -> file.extension == "jar" }
        val damaged = File(directory, "damaged.jar")
        damaged.writeBytes(byteArrayOf(1, 2, 3))
        damaged.setReadOnly()
        assertTrue(damaged.renameTo(jar))
        val module = ModuleCache(directory.toPath()).load(numbersModule(), stacktraces = false)

        assertTrue(module.exports.any { export -> export.name == "i32" })
        assertNotEquals(3L, jar.length())
    }

    @Test
    fun a_folder_that_cannot_be_written_falls_back_to_memory() = runTest {

        val blocked = File(InstrumentationRegistry.getInstrumentation().targetContext.cacheDir, "blocked")
        blocked.writeText("a file")
        val module = ModuleCache(File(blocked, "cache").toPath()).load(numbersModule(), stacktraces = false)

        assertTrue(module.exports.any { export -> export.name == "i32" })
    }
}
