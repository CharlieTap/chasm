package io.github.charlietap.chasm.compiled

import com.sun.management.UnixOperatingSystemMXBean
import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.internal.CompiledModulePayload
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes._payload
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.jvm.ClassOutput
import io.github.charlietap.chasm.jvm.CompileConfig
import io.github.charlietap.chasm.jvm.MemoryClassOutput
import io.github.charlietap.chasm.jvm.compile
import io.github.charlietap.klaas.ClassAccess
import io.github.charlietap.klaas.ClassType
import io.github.charlietap.klaas.Klaas
import kotlinx.coroutines.test.runTest
import java.lang.management.ManagementFactory
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import java.util.zip.ZipEntry
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotSame
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClassInputTest {

    private val directory: Path = Files.createTempDirectory("class-input")

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun `a jar loads`() = runTest {

        val jar = directory.resolve("module.jar")
        compile(fixture(DECLARATIONS), ClassOutput.jar(jar), CompileConfig(ENTRY_CLASS)).expect("compiles")

        val module = module(ClassInput.jar(jar), ENTRY_CLASS).expect("loads")

        assertEquals(listOf(I32(ACTIVE_DATA)), activeData(module))
    }

    @Test
    fun `a jar module loads with its module resource stored`() = runTest {

        val jar = directory.resolve("module.jar")
        compile(fixture(DECLARATIONS), ClassOutput.jar(jar), CompileConfig(ENTRY_CLASS)).expect("compiles")

        val method = JarFile(jar.toFile()).use { compiled -> compiled.getJarEntry(MODULE_PATH).method }
        val module = module(ClassInput.jar(jar), ENTRY_CLASS).expect("loads")

        assertEquals(ZipEntry.STORED, method)
        assertEquals(listOf(I32(ACTIVE_DATA)), activeData(module))
    }

    @Test
    fun `a jar whose module resource comes from another module with the same class name is malformed`() = runTest {

        val declarations = compiled(DECLARATIONS, ENTRY_CLASS)
        val adder = compiled(ADD, ENTRY_CLASS)
        val jar = directory.resolve("swapped.jar")
        writeJar(jar, declarations.classFiles, declarations.resources + (MODULE_PATH to adder.resources.getValue(MODULE_PATH)))

        val result = module(ClassInput.jar(jar), ENTRY_CLASS)

        assertRejected<CompiledModuleError.Malformed>("resource $MODULE_PATH belongs to another build of the module", result)
    }

    @Test
    fun `a directory loads`() = runTest {

        val classes = directory.resolve("classes")
        compile(fixture(DECLARATIONS), ClassOutput.directory(classes), CompileConfig(ENTRY_CLASS)).expect("compiles")

        val module = module(ClassInput.directory(classes), ENTRY_CLASS).expect("loads")

        assertEquals(listOf(I32(ACTIVE_DATA)), activeData(module))
    }

    @Test
    fun `memory class files and resources load`() = runTest {

        val output = compiled(DECLARATIONS, ENTRY_CLASS)

        val module = module(ClassInput.memory(output.classFiles, output.resources), ENTRY_CLASS).expect("loads")

        assertEquals(listOf(I32(ACTIVE_DATA)), activeData(module))
    }

    @Test
    fun `a missing path is unreadable`() {

        val missing = directory.resolve("missing")

        assertRejected<CompiledModuleError.Unreadable>("$missing cannot be read", module(ClassInput.jar(missing), ENTRY_CLASS))
        assertRejected<CompiledModuleError.Unreadable>("$missing cannot be read", module(ClassInput.directory(missing), ENTRY_CLASS))
    }

    @Test
    fun `a file that is not a jar is malformed`() {

        val jar = directory.resolve("garbage.jar")
        Files.write(jar, byteArrayOf(1, 2, 3))

        val result = module(ClassInput.jar(jar), ENTRY_CLASS)

        assertRejected<CompiledModuleError.Malformed>("$jar is not a jar", result)
    }

    @Test
    fun `a class that is not a compiled module is malformed`() {

        val classFiles = mapOf(PLAIN_CLASS to plainClass(PLAIN_CLASS))

        val result = module(ClassInput.memory(classFiles), PLAIN_CLASS)

        assertRejected<CompiledModuleError.Malformed>("class $PLAIN_CLASS is not a compiled module", result)
    }

    @Test
    fun `a file that is not a class file is malformed`() {

        val classFiles = mapOf(ENTRY_CLASS to byteArrayOf(1, 2, 3))

        val result = module(ClassInput.memory(classFiles), ENTRY_CLASS)

        val error = assertIs<ChasmResult.Error<CompiledModuleError>>(result).error
        assertIs<CompiledModuleError.Malformed>(error)
    }

    @Test
    fun `a class file that cannot be read is unreadable`() {

        val classes = directory.resolve("unreadable")
        val classFile = classes.resolve("${ENTRY_CLASS.replace('.', '/')}.class")
        Files.createDirectories(classFile.parent)
        Files.write(classFile, plainClass(ENTRY_CLASS))
        assertTrue(classFile.toFile().setReadable(false))

        val result = module(ClassInput.directory(classes), ENTRY_CLASS)

        assertRejected<CompiledModuleError.Unreadable>("class $ENTRY_CLASS cannot be read", result)
    }

    @Test
    fun `a class missing from the input is malformed`() {

        val result = module(ClassInput.memory(emptyMap()), ENTRY_CLASS)

        assertRejected<CompiledModuleError.Malformed>("class $ENTRY_CLASS was not found", result)
    }

    @Test
    fun `an entry class the parent already defines is malformed`() = runTest {

        val shadowing = ClassInputTest::class.java.name
        val output = compiled(ADD, shadowing)

        val result = module(ClassInput.memory(output.classFiles, output.resources), shadowing)

        assertRejected<CompiledModuleError.Malformed>("$shadowing is already defined by the runtime's class loader", result)
    }

    @Test
    fun `a nested class the parent also defines is never taken from the parent`() = runTest {

        val entry = NESTED_SHADOW_ENTRY
        val nested = `NestedShadow$Code0`::class.java.name
        val output = compiled(ADD, entry)
        assertTrue(nested in output.classFiles)

        val module = module(ClassInput.memory(output.classFiles, output.resources), entry).expect("loads")
        val instance = instance(store(module), module).expect("instantiates")

        assertEquals(listOf(I32(5)), function(instance, "add")(listOf(I32(2), I32(3))).expect("add"))
        val loader = artifactLoader(module)
        assertSame(loader, Class.forName(nested, false, loader).classLoader)
        assertNotSame(`NestedShadow$Code0`::class.java, Class.forName(nested, false, loader))
    }

    @Test
    fun `a jar missing one generated class is malformed`() = runTest {

        val output = compiled(DECLARATIONS, ENTRY_CLASS)
        val dropped = output.classFiles.keys.first { name -> name != ENTRY_CLASS }
        val jar = directory.resolve("incomplete.jar")
        writeJar(jar, output.classFiles - dropped, output.resources)

        val result = module(ClassInput.jar(jar), ENTRY_CLASS)

        val reason = "class $dropped of the module is missing from the input, does not link, or is defined by another class loader"
        assertRejected<CompiledModuleError.Malformed>(reason, result)
    }

    @Test
    fun `a jar replaced by rename after module() still serves the old data`() = runTest {

        val output = compiled(DECLARATIONS, ENTRY_CLASS)
        val jar = directory.resolve("module.jar")
        val replacement = directory.resolve("replacement.jar")
        writeJar(jar, output.classFiles, output.resources)
        writeJar(replacement, output.classFiles, output.resources.mapValues { entry -> ByteArray(entry.value.size) })

        val module = module(ClassInput.jar(jar), ENTRY_CLASS).expect("loads")
        Files.move(replacement, jar, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)

        assertEquals(listOf(I32(ACTIVE_DATA)), activeData(module))
        val replacedData = JarFile(jar.toFile()).use { replaced -> replaced.getInputStream(replaced.getJarEntry(MODULE_PATH)).readBytes() }
        assertTrue(replacedData.all { byte -> byte == 0.toByte() })
    }

    @Test
    fun `a module with a passive data segment after an active one loads from a jar`() = runTest {

        val jar = directory.resolve("module.jar")
        compile(fixture("data_passive_after_active"), ClassOutput.jar(jar), CompileConfig(ENTRY_CLASS)).expect("compiles")

        val module = module(ClassInput.jar(jar), ENTRY_CLASS).expect("loads")
        val instance = instance(store(module), module).expect("instantiates")

        assertEquals(listOf(I32(100)), function(instance, "read_passive")().expect("read_passive"))
    }

    @Test
    fun `dropping a passive data segment in one instance leaves another instance of the module intact`() = runTest {

        val output = ClassOutput.memory()
        compile(fixture("segment_passive_isolation"), output, CompileConfig("test.isolation.Module")).expect("compiles")
        val module = module(ClassInput.memory(output.classFiles, output.resources), "test.isolation.Module").expect("loads")
        val store = store(module)
        val first = instance(store, module).expect("instantiates")
        val second = instance(store, module).expect("instantiates")

        function(first, "drop")().expect("drops")

        assertEquals(listOf(I32(100)), function(second, "init")().expect("init"))
        assertIs<ChasmResult.Error<*>>(function(first, "init")())
    }

    @Test
    fun `a rejected jar is closed`() = runTest {

        val jar = directory.resolve("module.jar")
        compile(fixture(DECLARATIONS), ClassOutput.jar(jar), CompileConfig(ENTRY_CLASS)).expect("compiles")
        val system = ManagementFactory.getOperatingSystemMXBean() as UnixOperatingSystemMXBean
        val before = system.openFileDescriptorCount

        repeat(REJECTIONS) {
            assertIs<ChasmResult.Error<CompiledModuleError>>(module(ClassInput.jar(jar), PLAIN_CLASS))
        }

        assertTrue(system.openFileDescriptorCount - before < REJECTIONS, "rejected jars were left open")
        Files.delete(jar)
    }

    @Test
    fun `a module resource the parent also serves is read from the input`() = runTest {

        val output = compiled(DECLARATIONS, SHADOWED_DATA_ENTRY)
        val parentResource = checkNotNull(ClassInputTest::class.java.classLoader.getResource(SHADOWED_MODULE_PATH)) {
            "the parent serves no $SHADOWED_MODULE_PATH"
        }
        assertTrue(parentResource.readBytes().size < output.resources.getValue(SHADOWED_MODULE_PATH).size)

        val module = module(ClassInput.memory(output.classFiles, output.resources), SHADOWED_DATA_ENTRY).expect("loads")

        assertEquals(listOf(I32(ACTIVE_DATA)), activeData(module))
    }

    @Test
    fun `two inputs with the same class name load side by side`() = runTest {

        val adder = compiled(ADD, ENTRY_CLASS)
        val declarations = compiled(DECLARATIONS, ENTRY_CLASS)

        val adderInput = ClassInput.memory(adder.classFiles, adder.resources)
        val declarationsInput = ClassInput.memory(declarations.classFiles, declarations.resources)

        val adderModule = module(adderInput, ENTRY_CLASS).expect("adder loads")
        val declarationsModule = module(declarationsInput, ENTRY_CLASS).expect("declarations loads")
        val adderInstance = instance(store(adderModule), adderModule).expect("adder instantiates")

        assertEquals(listOf(I32(5)), function(adderInstance, "add")(listOf(I32(2), I32(3))).expect("add"))
        assertEquals(listOf(I32(ACTIVE_DATA)), activeData(declarationsModule))
        assertNotSame(artifactLoader(adderModule), artifactLoader(declarationsModule))
    }

    @Test
    fun `mutating the arrays given to memory input changes nothing`() = runTest {

        val output = compiled(DECLARATIONS, ENTRY_CLASS)
        val classFiles = output.classFiles.mapValues { entry -> entry.value.copyOf() }
        val resources = output.resources.mapValues { entry -> entry.value.copyOf() }

        val input = ClassInput.memory(classFiles, resources)
        classFiles.values.forEach { bytes -> bytes.fill(0) }
        resources.values.forEach { bytes -> bytes.fill(0) }
        val module = module(input, ENTRY_CLASS).expect("loads")

        assertEquals(listOf(I32(ACTIVE_DATA)), activeData(module))
    }

    private suspend fun compiled(
        fixture: String,
        className: String,
    ): MemoryClassOutput {

        val output = ClassOutput.memory()
        compile(fixture(fixture), output, CompileConfig(className)).expect("compiles")

        return output
    }

    private suspend fun activeData(module: Module): List<*> {

        val instance = instance(store(module), module).expect("instantiates")

        return function(instance, "active_data")().expect("active_data")
    }

    private fun artifactLoader(module: Module): ClassLoader {
        return checkNotNull((module._payload() as CompiledModulePayload).compiled.javaClass.classLoader)
    }

    private fun writeJar(
        jar: Path,
        classFiles: Map<String, ByteArray>,
        resources: Map<String, ByteArray>,
    ) {
        JarOutputStream(Files.newOutputStream(jar)).use { output ->
            classFiles.forEach { (name, bytes) -> output.entry(name.replace('.', '/') + ".class", bytes) }
            resources.forEach { (path, bytes) -> output.entry(path, bytes) }
        }
    }

    private fun JarOutputStream.entry(
        path: String,
        bytes: ByteArray,
    ) {
        putNextEntry(JarEntry(path))
        write(bytes)
        closeEntry()
    }

    private fun plainClass(name: String): ByteArray {

        val klaas = Klaas { classFileVersion = CLASS_FILE_VERSION }

        return klaas.beginClass(ClassType("L${name.replace('.', '/')};"), access = ClassAccess.Public).finish()
    }

    private companion object {
        const val CLASS_FILE_VERSION = 55
        const val ADD = "add"
        const val DECLARATIONS = "declarations"
        const val ACTIVE_DATA = 42
        const val REJECTIONS = 32
        const val ENTRY_CLASS = "chasm.compiled.input.WasmModule"
        const val MODULE_PATH = "chasm/compiled/input/WasmModule.chasmmodule"
        const val PLAIN_CLASS = "chasm.compiled.input.Plain"
        const val NESTED_SHADOW_ENTRY = "io.github.charlietap.chasm.compiled.NestedShadow"
        const val SHADOWED_DATA_ENTRY = "chasm.compiled.shadowed.WasmModule"
        const val SHADOWED_MODULE_PATH = "chasm/compiled/shadowed/WasmModule.chasmmodule"
    }
}
