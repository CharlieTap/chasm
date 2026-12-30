package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.ClassInput
import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.compiled.assertRejected
import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.jvm.ClassOutput
import io.github.charlietap.chasm.jvm.CompileConfig
import io.github.charlietap.chasm.jvm.compile
import kotlinx.coroutines.test.runTest
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.jar.JarFile
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertSame
import kotlin.test.assertTrue

class ClassInputOpenerTest {

    private val directory: Path = Files.createTempDirectory("class-input-opener")

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun `a jar replaced while it is opened is unreadable`() = runTest {

        val jar = directory.resolve("module.jar")
        val replacement = directory.resolve("replacement.jar")
        compile(fixture("declarations"), ClassOutput.jar(jar), CompileConfig("chasm.compiled.opener.WasmModule")).expect("compiles")
        Files.copy(jar, replacement)
        val opener = ClassInputOpener(ClassInputOpenerTest::class.java.classLoader, JarInputOpener(ReplacingFileKeyReader(replacement), StoredEntryMapper()), FileCodeSources())

        val result = opener.open(ClassInput.jar(jar), "chasm.compiled.opener.WasmModule")

        assertRejected<CompiledModuleError.Unreadable>("the jar at $jar was replaced while it was opened", result)
    }

    @Test
    fun `a jar without a file identity is unreadable`() = runTest {

        val jar = directory.resolve("module.jar")
        compile(fixture("declarations"), ClassOutput.jar(jar), CompileConfig("chasm.compiled.opener.WasmModule")).expect("compiles")
        val opener = ClassInputOpener(ClassInputOpenerTest::class.java.classLoader, JarInputOpener(MissingFileKeyReader(), StoredEntryMapper()), FileCodeSources())

        val result = opener.open(ClassInput.jar(jar), "chasm.compiled.opener.WasmModule")

        assertRejected<CompiledModuleError.Unreadable>("the jar at $jar has no file identity to detect its replacement", result)
    }

    @Test
    fun `a jar opened without replacement serves code and resources from the same file`() = runTest {

        val jar = directory.resolve("module.jar")
        compile(fixture("declarations"), ClassOutput.jar(jar), CompileConfig("chasm.compiled.opener.WasmModule")).expect("compiles")
        val opener = ClassInputOpener(ClassInputOpenerTest::class.java.classLoader, JarInputOpener(AttributeFileKeyReader(), StoredEntryMapper()), FileCodeSources())

        val opened = assertIs<ChasmResult.Success<OpenedInput>>(opener.open(ClassInput.jar(jar), "chasm.compiled.opener.WasmModule")).result

        val entry = Class.forName("chasm.compiled.opener.WasmModule", false, opened.loader)
        val expected = JarFile(jar.toFile()).use { file ->
            file.getInputStream(file.getJarEntry(moduleResource("chasm/compiled/opener/WasmModule"))).readBytes()
        }
        val served = assertNotNull(opened.resources.data(moduleResource("chasm/compiled/opener/WasmModule"))).open().use { reader ->
            reader.read(0, expected.size)
        }
        assertSame(opened.loader, entry.classLoader)
        assertContentEquals(expected, served)
        opened.jar?.close()
        opened.archive?.close()
    }

    @Test
    fun `classes from a jar have the jar as their code source and belong to the opened loader`() = runTest {

        val jar = directory.resolve("module.jar")
        compile(fixture("declarations"), ClassOutput.jar(jar), CompileConfig("chasm.compiled.opener.WasmModule")).expect("compiles")
        val opener = ClassInputOpener(ClassInputOpenerTest::class.java.classLoader, JarInputOpener(AttributeFileKeyReader(), StoredEntryMapper()), FileCodeSources())

        val opened = assertIs<ChasmResult.Success<OpenedInput>>(opener.open(ClassInput.jar(jar), "chasm.compiled.opener.WasmModule")).result
        val entry = Class.forName("chasm.compiled.opener.WasmModule", false, opened.loader)

        assertEquals(jar.toAbsolutePath().toUri().toURL(), entry.protectionDomain.codeSource.location)
        assertSame(opened.loader, entry.protectionDomain.classLoader)
        opened.jar?.close()
        opened.archive?.close()
    }

    @Test
    fun `classes from a directory have the directory as their code source`() = runTest {

        val classes = directory.resolve("classes")
        compile(fixture("declarations"), ClassOutput.directory(classes), CompileConfig("chasm.compiled.opener.WasmModule")).expect("compiles")
        val opener = ClassInputOpener(ClassInputOpenerTest::class.java.classLoader, JarInputOpener(AttributeFileKeyReader(), StoredEntryMapper()), FileCodeSources())

        val opened = assertIs<ChasmResult.Success<OpenedInput>>(opener.open(ClassInput.directory(classes), "chasm.compiled.opener.WasmModule")).result
        val entry = Class.forName("chasm.compiled.opener.WasmModule", false, opened.loader)

        assertEquals(classes.toAbsolutePath().toUri().toURL(), entry.protectionDomain.codeSource.location)
        assertTrue(entry.protectionDomain.codeSource.location.toString().endsWith("/"))
        assertSame(opened.loader, entry.protectionDomain.classLoader)
    }

    @Test
    fun `classes from memory keep the loader's default domain`() = runTest {

        val output = ClassOutput.memory()
        compile(fixture("declarations"), output, CompileConfig("chasm.compiled.opener.WasmModule")).expect("compiles")
        val opener = ClassInputOpener(ClassInputOpenerTest::class.java.classLoader, JarInputOpener(AttributeFileKeyReader(), StoredEntryMapper()), FileCodeSources())

        val opened = assertIs<ChasmResult.Success<OpenedInput>>(opener.open(ClassInput.memory(output.classFiles, output.resources), "chasm.compiled.opener.WasmModule")).result
        val entry = Class.forName("chasm.compiled.opener.WasmModule", false, opened.loader)

        assertNull(entry.protectionDomain.codeSource.location)
        assertSame(opened.loader, entry.protectionDomain.classLoader)
    }

    private class ReplacingFileKeyReader(
        private val replacement: Path,
    ) : FileKeyReader {

        private val keys = AttributeFileKeyReader()
        private var replaced = false

        override fun key(path: Path): Any? {

            val key = keys.key(path)

            if (!replaced) {
                Files.move(replacement, path, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
                replaced = true
            }

            return key
        }
    }

    private class MissingFileKeyReader : FileKeyReader {

        override fun key(path: Path): Any? {
            return null
        }
    }
}
