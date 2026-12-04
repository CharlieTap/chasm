package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.ClassInput
import io.github.charlietap.chasm.compiled.code.fixture
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.embedding.error.ModuleError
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
import kotlin.test.assertSame

class ClassInputOpenerTest {

    private val directory: Path = Files.createTempDirectory("class-input-opener")

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun `a jar replaced while it is opened is malformed`() = runTest {

        val jar = directory.resolve("module.jar")
        val replacement = directory.resolve("replacement.jar")
        compile(fixture("declarations"), ClassOutput.jar(jar), CompileConfig("chasm.compiled.opener.WasmModule")).expect("compiles")
        Files.copy(jar, replacement)
        val opener = ClassInputOpener(ClassInputOpenerTest::class.java.classLoader, JarInputOpener(ReplacingFileKeyReader(replacement), StoredEntryMapper()))

        val result = opener.open(ClassInput.jar(jar), "chasm.compiled.opener.WasmModule")

        val expected = ModuleError.Malformed("Compiled module rejected: the jar at $jar was replaced while it was opened")
        assertEquals(ChasmResult.Error(expected), result)
    }

    @Test
    fun `a jar without a file identity is malformed`() = runTest {

        val jar = directory.resolve("module.jar")
        compile(fixture("declarations"), ClassOutput.jar(jar), CompileConfig("chasm.compiled.opener.WasmModule")).expect("compiles")
        val opener = ClassInputOpener(ClassInputOpenerTest::class.java.classLoader, JarInputOpener(MissingFileKeyReader(), StoredEntryMapper()))

        val result = opener.open(ClassInput.jar(jar), "chasm.compiled.opener.WasmModule")

        val expected = ModuleError.Malformed("Compiled module rejected: the jar at $jar has no file identity to detect its replacement")
        assertEquals(ChasmResult.Error(expected), result)
    }

    @Test
    fun `a jar opened without replacement serves code and resources from the same file`() = runTest {

        val jar = directory.resolve("module.jar")
        compile(fixture("declarations"), ClassOutput.jar(jar), CompileConfig("chasm.compiled.opener.WasmModule")).expect("compiles")
        val opener = ClassInputOpener(ClassInputOpenerTest::class.java.classLoader, JarInputOpener(AttributeFileKeyReader(), StoredEntryMapper()))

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
