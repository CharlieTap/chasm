package io.github.charlietap.chasm.compiled

import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.internal.CompiledModulePayload
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.error.ModuleError
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes._payload
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.jvm.ClassOutput
import io.github.charlietap.chasm.jvm.CompileConfig
import io.github.charlietap.chasm.jvm.MemoryClassOutput
import io.github.charlietap.chasm.jvm.compile
import kotlinx.coroutines.test.runTest
import java.io.ByteArrayInputStream
import java.io.IOException
import java.io.InputStream
import java.net.URLClassLoader
import java.nio.file.Files
import java.nio.file.Path
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull

class LoadedCodeTest {

    private val directory: Path = Files.createTempDirectory("loaded-code")

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun `a module loads from a caller's class loader`() = runTest {

        val classes = directory.resolve("classes")
        compile(fixture(ADD), ClassOutput.directory(classes), CompileConfig(ENTRY_CLASS)).expect("compiles")
        val loader = URLClassLoader(arrayOf(classes.toUri().toURL()), CompiledModule::class.java.classLoader)

        val module = module(loader, ENTRY_CLASS).expect("loads")
        val instance = instance(store(module), module).expect("instantiates")

        assertEquals(listOf(I32(5)), function(instance, "add")(listOf(I32(2), I32(3))).expect("add"))
    }

    @Test
    fun `a module with data segments loads its data through its own loader`() = runTest {

        val classes = directory.resolve("classes")
        compile(fixture(DECLARATIONS), ClassOutput.directory(classes), CompileConfig(ENTRY_CLASS)).expect("compiles")
        val loader = URLClassLoader(arrayOf(classes.toUri().toURL()), CompiledModule::class.java.classLoader)

        val module = module(loader, ENTRY_CLASS).expect("loads")
        val instance = instance(store(module), module).expect("instantiates")

        assertEquals(listOf(I32(ACTIVE_DATA)), function(instance, "active_data")().expect("active_data"))
    }

    @Test
    fun `a caller's loader that serves no resources cannot load a module`() = runTest {

        val output = ClassOutput.memory()
        compile(fixture(DECLARATIONS), output, CompileConfig(ENTRY_CLASS)).expect("compiles")

        val result = module(ClassesOnly(output), ENTRY_CLASS)

        assertEquals(ChasmResult.Error(ModuleError.Malformed("Compiled module rejected: resource $MODULE_PATH is missing")), result)
    }

    @Test
    fun `a module loads from a caller's loader that serves each resource only once`() = runTest {

        val output = ClassOutput.memory()
        compile(fixture(DECLARATIONS), output, CompileConfig(ENTRY_CLASS)).expect("compiles")

        val module = module(ResourcesOnce(output), ENTRY_CLASS).expect("loads")
        val instance = instance(store(module), module).expect("instantiates")

        assertEquals(listOf(I32(ACTIVE_DATA)), function(instance, "active_data")().expect("active_data"))
    }

    @Test
    fun `a traced module reads its trap sites from a caller's loader that serves each resource only once`() = runTest {

        val output = ClassOutput.memory()
        compile(fixture(DECLARATIONS), output, CompileConfig(ENTRY_CLASS, runtime = RuntimeConfig(stacktraces = true))).expect("compiles")

        val module = module(ResourcesOnce(output), ENTRY_CLASS).expect("loads")

        assertNotNull((module._payload() as CompiledModulePayload).trapSites)
    }

    @Test
    fun `a caller's loader whose module resource cannot be read cannot load a module`() = runTest {

        val output = ClassOutput.memory()
        compile(fixture(DECLARATIONS), output, CompileConfig(ENTRY_CLASS)).expect("compiles")

        val result = module(UnreadableResources(output), ENTRY_CLASS)

        assertEquals(ChasmResult.Error(ModuleError.Malformed("Compiled module rejected: resource $MODULE_PATH cannot be read")), result)
    }

    private class ClassesOnly(
        private val output: MemoryClassOutput,
    ) : ClassLoader(CompiledModule::class.java.classLoader) {

        override fun findClass(name: String): Class<*> {

            val bytes = output.classFiles[name] ?: throw ClassNotFoundException(name)

            return defineClass(name, bytes, 0, bytes.size)
        }
    }

    private class ResourcesOnce(
        private val output: MemoryClassOutput,
    ) : ClassLoader(CompiledModule::class.java.classLoader) {

        private val served = HashSet<String>()

        override fun findClass(name: String): Class<*> {

            val bytes = output.classFiles[name] ?: throw ClassNotFoundException(name)

            return defineClass(name, bytes, 0, bytes.size)
        }

        override fun getResourceAsStream(name: String): InputStream? {

            val bytes = output.resources[name] ?: return null
            if (!served.add(name)) {
                return null
            }

            return ByteArrayInputStream(bytes)
        }
    }

    private class UnreadableResources(
        private val output: MemoryClassOutput,
    ) : ClassLoader(CompiledModule::class.java.classLoader) {

        override fun findClass(name: String): Class<*> {

            val bytes = output.classFiles[name] ?: throw ClassNotFoundException(name)

            return defineClass(name, bytes, 0, bytes.size)
        }

        override fun getResourceAsStream(name: String): InputStream? {

            if (name !in output.resources) {
                return null
            }

            return UnreadableStream()
        }
    }

    private class UnreadableStream : InputStream() {

        override fun read(): Int {
            throw IOException("the stream cannot be read")
        }
    }

    private companion object {
        const val ADD = "add"
        const val DECLARATIONS = "declarations"
        const val ACTIVE_DATA = 42
        const val ENTRY_CLASS = "chasm.compiled.loaded.WasmModule"
        const val MODULE_PATH = "chasm/compiled/loaded/WasmModule.chasmmodule"
    }
}
