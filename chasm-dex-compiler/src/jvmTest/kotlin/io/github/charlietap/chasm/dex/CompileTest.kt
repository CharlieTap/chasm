package io.github.charlietap.chasm.dex

import com.android.tools.smali.dexlib2.Opcodes
import com.android.tools.smali.dexlib2.dexbacked.DexBackedClassDef
import com.android.tools.smali.dexlib2.dexbacked.DexBackedDexFile
import com.android.tools.smali.dexlib2.iface.instruction.WideLiteralInstruction
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getError
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.compiled.format.COMPILED_RUNTIME_ABI
import io.github.charlietap.chasm.compiled.format.UNPINNED_OFFSET
import io.github.charlietap.chasm.compiler.backend.dex.DexBackend
import io.github.charlietap.chasm.compiler.backend.dex.abi.ART_BYTE_ARRAY_BASE_OFFSET
import io.github.charlietap.chasm.compiler.backend.module.EntryGroup
import io.github.charlietap.chasm.compiler.backend.module.ModulePlan
import io.github.charlietap.chasm.compiler.backend.module.TypePlan
import io.github.charlietap.chasm.compiler.backend.shape.StagedCode
import io.github.charlietap.chasm.compiler.backend.shape.StagedResource
import io.github.charlietap.chasm.compiler.backend.target.EmissionFailure
import io.github.charlietap.chasm.compiler.backend.target.FunctionOutcomes
import io.github.charlietap.chasm.compiler.backend.target.ModuleEmitter
import io.github.charlietap.chasm.compiler.backend.target.SealedModule
import io.github.charlietap.chasm.compiler.backend.target.SourceFacts
import io.github.charlietap.chasm.compiler.backend.target.TargetBackend
import io.github.charlietap.chasm.compiler.driver.ClassNames
import io.github.charlietap.chasm.compiler.driver.ModuleInput
import io.github.charlietap.chasm.compiler.driver.StagedArtifact
import io.github.charlietap.chasm.compiler.driver.StagedFile
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.dexter.DexFragment
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runTest
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.file.Files
import java.nio.file.Path
import java.security.MessageDigest
import java.util.TimeZone
import java.util.jar.JarFile
import java.util.zip.ZipEntry
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue

class CompileTest {

    private val directory: Path = Files.createTempDirectory("dex-compile")

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun `a module compiles to DEX files and the resources it needs`() = runTest {

        val bytes = module("declarations")
        val output = DexOutput.memory()

        val info = compile(bytes, output, CompileConfig("test.compiled.declarations.Module")).expect("compiles")

        assertEquals(List(output.dexFiles.size) { index -> if (index == 0) "classes.dex" else "classes${index + 1}.dex" }, info.dexFiles)
        assertEquals(listOf("test/compiled/declarations/Module.chasmmodule", "assets/art-profile/baseline.prof"), info.resources)
        assertTrue(output.resources.getValue("test/compiled/declarations/Module.chasmmodule").isNotEmpty())
        assertTrue("test.compiled.declarations.Module" in info.classes)
        assertTrue(info.classes.all { name -> name.startsWith("test.compiled.declarations.Module") })
        assertTrue("Ltest/compiled/declarations/Module;" in classTypes(output.dexFiles))
        assertEquals(COMPILED_RUNTIME_ABI, info.runtimeAbi)
        assertEquals(sha256(bytes), info.sourceHash)
        assertNull(info.diagnostics)
    }

    @Test
    fun `a module without data segments still writes its module resource`() = runTest {

        val output = DexOutput.memory()

        val info = compile(EMPTY_MODULE, output, CompileConfig("test.empty.Module")).expect("compiles")

        assertEquals(listOf("test/empty/Module.chasmmodule", "assets/art-profile/baseline.prof"), info.resources)
        assertEquals(setOf("test/empty/Module.chasmmodule", "assets/art-profile/baseline.prof"), output.resources.keys)
        assertEquals(listOf("classes.dex"), info.dexFiles)
    }

    @Test
    fun `stack traces add the trap sites resource`() = runTest {

        val traced = DexOutput.memory()
        val plain = DexOutput.memory()

        val tracedConfig = CompileConfig("test.sites.Module", RuntimeConfig(stacktraces = true))
        val tracedInfo = compile(module("trap_diagnostics"), traced, tracedConfig).expect("compiles")
        val plainInfo = compile(module("trap_diagnostics"), plain, CompileConfig("test.sites.Module")).expect("compiles")

        assertEquals(Diagnostics("test/sites/Module.sites"), tracedInfo.diagnostics)
        assertTrue("test/sites/Module.sites" in tracedInfo.resources)
        assertTrue(traced.resources.getValue("test/sites/Module.sites").isNotEmpty())
        assertNull(plainInfo.diagnostics)
        assertTrue(plain.resources.keys.none { path -> path.endsWith(".sites") })
    }

    @Test
    fun `an invalid class name is a configuration error`() = runTest {

        val output = DexOutput.memory()

        val result = compile(EMPTY_MODULE, output, CompileConfig("test.1invalid.Module"))

        assertIs<CompileError.InvalidConfiguration>(assertIs<ChasmResult.Error<CompileError>>(result).error)
        assertTrue(output.dexFiles.isEmpty())
    }

    @Test
    fun `each unreadable, malformed or invalid input has its own error`() = runTest {

        val missing = compile(directory.resolve("missing.wasm"), DexOutput.memory(), CompileConfig("test.missing.Module"))
        val malformed = compile(byteArrayOf(1, 2, 3), DexOutput.memory(), CompileConfig("test.malformed.Module"))
        val invalid = compile(module("invalid"), DexOutput.memory(), CompileConfig("test.invalid.Module"))

        assertIs<CompileError.Unreadable>(assertIs<ChasmResult.Error<CompileError>>(missing).error)
        assertIs<CompileError.Malformed>(assertIs<ChasmResult.Error<CompileError>>(malformed).error)
        assertIs<CompileError.Invalid>(assertIs<ChasmResult.Error<CompileError>>(invalid).error)
    }

    @Test
    fun `an unsupported function is reported by its index`() = runTest {

        val result = compile(module("simd"), DexOutput.memory(), CompileConfig("test.simd.Module"))

        val error = assertIs<CompileError.Unsupported>(assertIs<ChasmResult.Error<CompileError>>(result).error)
        assertEquals(setOf(2), error.functionIndices)
        assertTrue("2 (" in error.message, error.message)
    }

    @Test
    fun `a module with a 64-bit memory is unsupported`() = runTest {

        val output = DexOutput.memory()

        val result = compile(module("memory64"), output, CompileConfig("test.memory64.Module"))

        val error = assertIs<CompileError.Unsupported>(assertIs<ChasmResult.Error<CompileError>>(result).error)
        assertEquals("memory64 is unsupported", error.message)
        assertEquals(emptySet(), error.functionIndices)
        assertTrue(output.dexFiles.isEmpty())
    }

    @Test
    fun `an unsupported error lists ten functions and counts the rest`() = runTest {

        val result = compile(module("many_simd"), DexOutput.memory(), CompileConfig("test.many.Module"))

        val error = assertIs<CompileError.Unsupported>(assertIs<ChasmResult.Error<CompileError>>(result).error)
        assertEquals((0 until 12).toSet(), error.functionIndices)
        assertTrue(error.message.endsWith(" and 2 more"), error.message)
        assertFalse("10 (" in error.message, error.message)
    }

    @Test
    fun `a failed compile writes nothing`() = runTest {

        val classes = directory.resolve("classes")
        val jar = directory.resolve("module.jar")
        val memory = DexOutput.memory()

        val config = CompileConfig("test.failed.Module")

        assertIs<ChasmResult.Error<CompileError>>(compile(module("simd"), DexOutput.directory(classes), config))
        assertIs<ChasmResult.Error<CompileError>>(compile(module("simd"), DexOutput.jar(jar), config))
        assertIs<ChasmResult.Error<CompileError>>(compile(module("simd"), memory, config))

        assertFalse(Files.exists(classes))
        assertFalse(Files.exists(jar))
        assertTrue(memory.dexFiles.isEmpty() && memory.resources.isEmpty())
        Files.list(directory).use { files -> assertEquals(0L, files.count()) }
    }

    @Test
    fun `compiling a module twice gives identical bytes`() = runTest {

        val first = DexOutput.memory()
        val second = DexOutput.memory()

        compile(module("managed_objects"), first, CompileConfig("test.twice.Module")).expect("compiles first")
        compile(module("managed_objects"), second, CompileConfig("test.twice.Module")).expect("compiles second")

        assertEquals(first.dexFiles.size, second.dexFiles.size)
        first.dexFiles.zip(second.dexFiles).forEach { (expected, actual) -> assertContentEquals(expected, actual) }
        assertEquals(first.resources.keys, second.resources.keys)
        first.resources.forEach { (path, bytes) -> assertContentEquals(bytes, second.resources.getValue(path), path) }
    }

    @Test
    fun `a module compiles to the same output from a file as from its bytes`() = runTest {

        val bytes = module("declarations")
        val file = Files.write(directory.resolve("declarations.wasm"), bytes)
        val fromFile = DexOutput.memory()
        val fromBytes = DexOutput.memory()

        compile(file, fromFile, CompileConfig("test.same.Module")).expect("compiles from the file")
        compile(bytes, fromBytes, CompileConfig("test.same.Module")).expect("compiles from the bytes")

        fromBytes.dexFiles.zip(fromFile.dexFiles).forEach { (expected, actual) -> assertContentEquals(expected, actual) }
        assertEquals(fromBytes.resources.keys, fromFile.resources.keys)
    }

    @Test
    fun `a jar holds the DEX files and the resources`() = runTest {

        val jar = directory.resolve("module.jar")

        val info = compile(module("declarations"), DexOutput.jar(jar), CompileConfig("test.jar.Module")).expect("compiles")

        JarFile(jar.toFile()).use { file ->
            val names = file.entries().toList().map { entry -> entry.name }
            assertEquals(info.dexFiles + info.resources, names)
            assertEquals(ZipEntry.STORED, file.getJarEntry("test/jar/Module.chasmmodule").method)
        }
    }

    @Test
    fun `a jar stores its DEX files uncompressed by default and deflates them when asked`() = runTest {

        val stored = directory.resolve("stored.jar")
        val deflated = directory.resolve("deflated.jar")

        compile(module("declarations"), DexOutput.jar(stored), CompileConfig("test.stored.Module")).expect("compiles stored")
        val deflatedOutput = DexOutput.jar(deflated, DexCompression.DEFLATE)
        compile(module("declarations"), deflatedOutput, CompileConfig("test.deflated.Module")).expect("compiles deflated")

        JarFile(stored.toFile()).use { file ->
            assertEquals(ZipEntry.STORED, file.getJarEntry("classes.dex").method)
            assertEquals(ZipEntry.STORED, file.getJarEntry("test/stored/Module.chasmmodule").method)
        }
        JarFile(deflated.toFile()).use { file ->
            assertEquals(ZipEntry.DEFLATED, file.getJarEntry("classes.dex").method)
            assertEquals(ZipEntry.STORED, file.getJarEntry("test/deflated/Module.chasmmodule").method)
        }
    }

    @Test
    fun `a jar stores the sites resource uncompressed`() = runTest {

        val jar = directory.resolve("sites.jar")

        compile(module("trap_diagnostics"), DexOutput.jar(jar, DexCompression.DEFLATE), CompileConfig("test.sites.Module", RuntimeConfig(stacktraces = true)))
            .expect("compiles")

        JarFile(jar.toFile()).use { file ->
            val sites = file.getJarEntry("test/sites/Module.sites")
            assertEquals(ZipEntry.STORED, sites.method)
            assertEquals(sites.size, sites.compressedSize)
        }
    }

    @Test
    fun `every uncompressed DEX file starts on a four byte boundary`() {

        val dexFirst: (JarDexOutput) -> Unit = { output ->
            output.dexFile("classes.dex", ByteArray(5) { index -> index.toByte() })
            output.resource("é/Ünïcode.sites", ByteArray(5) { index -> index.toByte() })
            output.dexFile("classes2.dex", ByteArray(7) { index -> index.toByte() })
            output.resource("a/Module.sites", ByteArray(9) { index -> index.toByte() })
            output.resource("a/Module.chasmmodule", ByteArray(3))
            output.dexFile("classes3.dex", ByteArray(1))
        }
        val resourceFirst: (JarDexOutput) -> Unit = { output ->
            output.resource("é/Ünïcode.sites", ByteArray(5) { index -> index.toByte() })
            output.dexFile("classes.dex", ByteArray(5) { index -> index.toByte() })
            output.resource("a/Module.sites", ByteArray(9) { index -> index.toByte() })
            output.dexFile("classes2.dex", ByteArray(7) { index -> index.toByte() })
            output.resource("a/Module.chasmmodule", ByteArray(3))
            output.dexFile("classes3.dex", ByteArray(1))
        }

        listOf(dexFirst, resourceFirst).forEachIndexed { order, write ->

            val jar = directory.resolve("aligned$order.jar")
            val output = JarDexOutput(jar, DexCompression.NONE)
            write(output)
            output.commit()

            val bytes = Files.readAllBytes(jar)
            val buffer = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
            val endOfDirectory = (bytes.size - 22 downTo 0).first { candidate -> buffer.getInt(candidate) == 0x06054b50 }
            val entryCount = buffer.getShort(endOfDirectory + 10).toInt()
            val dexDataOffsets = mutableMapOf<String, Int>()
            val dexMethods = mutableMapOf<String, Int>()
            val alignmentValues = mutableMapOf<String, Int>()
            var magicFields = 0
            var directoryOffset = buffer.getInt(endOfDirectory + 16)
            repeat(entryCount) {

                val method = buffer.getShort(directoryOffset + 10).toInt()
                val nameLength = buffer.getShort(directoryOffset + 28).toInt()
                val directoryExtraLength = buffer.getShort(directoryOffset + 30).toInt()
                val commentLength = buffer.getShort(directoryOffset + 32).toInt()
                val localOffset = buffer.getInt(directoryOffset + 42)
                val name = String(bytes, directoryOffset + 46, nameLength, Charsets.UTF_8)

                val localNameLength = buffer.getShort(localOffset + 26).toInt()
                val localExtraLength = buffer.getShort(localOffset + 28).toInt()
                val extraStart = localOffset + 30 + localNameLength
                var fieldOffset = extraStart
                while (fieldOffset < extraStart + localExtraLength) {
                    val fieldId = buffer.getShort(fieldOffset).toInt() and 0xFFFF
                    val fieldLength = buffer.getShort(fieldOffset + 2).toInt()
                    if (fieldId == 0xCAFE) {
                        magicFields += 1
                    }
                    if (fieldId == 0xD935) {
                        alignmentValues[name] = buffer.getShort(fieldOffset + 4).toInt()
                    }
                    fieldOffset += 4 + fieldLength
                }

                if (name.endsWith(".dex")) {
                    dexDataOffsets[name] = extraStart + localExtraLength
                    dexMethods[name] = method
                }
                directoryOffset += 46 + nameLength + directoryExtraLength + commentLength
            }

            assertEquals(setOf("classes.dex", "classes2.dex", "classes3.dex"), dexDataOffsets.keys)
            dexDataOffsets.forEach { (name, dataOffset) -> assertEquals(0, dataOffset % 4, "$name starts at $dataOffset") }
            assertEquals(mapOf("classes.dex" to 0, "classes2.dex" to 0, "classes3.dex" to 0), dexMethods)
            assertEquals(mapOf("classes.dex" to 4, "classes2.dex" to 4, "classes3.dex" to 4), alignmentValues)
            assertEquals(1, magicFields)
            JarFile(jar.toFile()).use { file ->
                assertContentEquals(ByteArray(5) { index -> index.toByte() }, file.getInputStream(file.getJarEntry("é/Ünïcode.sites")).readBytes())
                assertContentEquals(ByteArray(7) { index -> index.toByte() }, file.getInputStream(file.getJarEntry("classes2.dex")).readBytes())
                assertEquals(ZipEntry.STORED, file.getJarEntry("a/Module.sites").method)
            }
        }
    }

    @Test
    fun `a directory holds the DEX files and the resources`() = runTest {

        val classes = directory.resolve("classes")

        val info = compile(module("declarations"), DexOutput.directory(classes), CompileConfig("test.directory.Module")).expect("compiles")

        (info.dexFiles + info.resources).forEach { path -> assertTrue(Files.isRegularFile(classes.resolve(path)), path) }
    }

    @Test
    fun `an empty directory takes a compile`() = runTest {

        val classes = Files.createDirectory(directory.resolve("classes"))

        compile(EMPTY_MODULE, DexOutput.directory(classes), CompileConfig("test.empty.Module")).expect("compiles")

        assertTrue(Files.isRegularFile(classes.resolve("classes.dex")))
    }

    @Test
    fun `a non-empty directory is an output error`() = runTest {

        val classes = Files.createDirectory(directory.resolve("classes"))
        val stale = Files.write(classes.resolve("classes3.dex"), byteArrayOf(1))

        val result = compile(EMPTY_MODULE, DexOutput.directory(classes), CompileConfig("test.stale.Module"))

        val error = assertIs<CompileError.OutputFailed>(assertIs<ChasmResult.Error<CompileError>>(result).error)
        assertTrue("is not empty" in error.message && "DexOutput.directory" in error.message, error.message)
        assertFalse(Files.exists(classes.resolve("classes.dex")))
        assertContentEquals(byteArrayOf(1), Files.readAllBytes(stale))
    }

    @Test
    fun `a directory write that fails part way removes what it wrote`() = runTest {

        val classes = directory.resolve("classes")
        val staged = StagedArtifact(listOf(StagedFile("classes.dex", byteArrayOf(1))), listOf(StagedResource("classes.dex/Module.chasmmodule", byteArrayOf(2))))

        val failure = staged.commit(DexArtifactDestination(DexOutput.directory(classes))).getError()

        assertIs<IOException>(failure)
        assertFalse(Files.exists(classes))
        compile(EMPTY_MODULE, DexOutput.directory(classes), CompileConfig("test.retried.Module")).expect("compiles again")
    }

    @Test
    fun `written DEX files, resources and jars are read-only`() = runTest {

        val classes = directory.resolve("classes")
        val jar = directory.resolve("module.jar")

        val info = compile(module("declarations"), DexOutput.directory(classes), CompileConfig("test.readonly.Module")).expect("compiles")
        compile(module("declarations"), DexOutput.jar(jar), CompileConfig("test.readonly.Module")).expect("compiles")

        (info.dexFiles + info.resources).forEach { path -> assertFalse(classes.resolve(path).toFile().canWrite(), path) }
        assertFalse(jar.toFile().canWrite())
    }

    @Test
    fun `a jar is the same whatever the default time zone`() = runTest {

        val first = directory.resolve("first.jar")
        val second = directory.resolve("second.jar")
        val zone = TimeZone.getDefault()

        try {
            TimeZone.setDefault(TimeZone.getTimeZone("UTC"))
            compile(module("declarations"), DexOutput.jar(first), CompileConfig("test.zone.Module")).expect("compiles in UTC")
            TimeZone.setDefault(TimeZone.getTimeZone("Pacific/Kiritimati"))
            compile(module("declarations"), DexOutput.jar(second), CompileConfig("test.zone.Module")).expect("compiles in UTC+14")
        } finally {
            TimeZone.setDefault(zone)
        }

        assertContentEquals(Files.readAllBytes(first), Files.readAllBytes(second))
    }

    @Test
    fun `a jar is replaced by the next compile`() = runTest {

        val jar = directory.resolve("module.jar")

        compile(module("declarations"), DexOutput.jar(jar), CompileConfig("test.first.Module")).expect("compiles first")
        compile(EMPTY_MODULE, DexOutput.jar(jar), CompileConfig("test.second.Module", baselineProfile = false)).expect("compiles second")

        JarFile(jar.toFile()).use { file ->
            assertEquals(listOf("classes.dex", "test/second/Module.chasmmodule"), file.entries().toList().map { entry -> entry.name })
        }
        Files.list(directory).use { files -> assertEquals(listOf(jar), files.toList()) }
    }

    @Test
    fun `turning the baseline profile off changes nothing else`() = runTest {

        val profiled = DexOutput.memory()
        val plain = DexOutput.memory()

        val profiledInfo = compile(module("declarations"), profiled, CompileConfig("test.profiletoggle.Module")).expect("compiles")
        val plainInfo = compile(module("declarations"), plain, CompileConfig("test.profiletoggle.Module", baselineProfile = false)).expect("compiles")

        assertEquals(plainInfo.resources + "assets/art-profile/baseline.prof", profiledInfo.resources)
        assertEquals(plain.resources.keys + "assets/art-profile/baseline.prof", profiled.resources.keys)
        assertEquals(plain.dexFiles.size, profiled.dexFiles.size)
        plain.dexFiles.zip(profiled.dexFiles).forEach { (expected, actual) -> assertContentEquals(expected, actual) }
        plain.resources.forEach { (path, bytes) -> assertContentEquals(bytes, profiled.resources.getValue(path), path) }
    }

    @Test
    fun `a compiled jar's baseline profile names its first DEX file by the checksum the jar records`() = runTest {

        val jar = directory.resolve("profiled.jar")

        compile(module("declarations"), DexOutput.jar(jar), CompileConfig("test.profiled.Module")).expect("compiles")

        JarFile(jar.toFile()).use { file ->
            val entry = file.getJarEntry("assets/art-profile/baseline.prof")
            val profile = ByteBuffer.wrap(file.getInputStream(entry).use { stream -> stream.readBytes() }).order(ByteOrder.LITTLE_ENDIAN)
            val firstSection = profile.getInt(16)

            assertEquals(file.getJarEntry("classes.dex").crc.toInt(), profile.getInt(firstSection + Short.SIZE_BYTES))
        }
    }

    @Test
    fun `a profile for two DEX files matches the checksums a jar records, stored or deflated`() = runTest {

        val first = DexOutput.memory()
        val second = DexOutput.memory()
        compile(module("declarations"), first, CompileConfig("test.twofiles.first.Module", baselineProfile = false)).expect("compiles first")
        compile(module("managed_objects"), second, CompileConfig("test.twofiles.second.Module", baselineProfile = false)).expect("compiles second")
        val dexFiles = listOf(StagedFile("classes.dex", first.dexFiles.first()), StagedFile("classes2.dex", second.dexFiles.first()))
        val profiles = dexFiles.map { file -> DexFileProfiler().profile(file) }
        val encoded = BaselineProfileEncoder().encode(profiles)

        DexCompression.entries.forEach { compression ->

            val jar = directory.resolve("$compression.jar")
            val output = JarDexOutput(jar, compression)
            dexFiles.forEach { file -> output.dexFile(file.name, file.bytes) }
            output.resource("assets/art-profile/baseline.prof", encoded)
            output.commit()

            JarFile(jar.toFile()).use { file ->
                val stored = file.getInputStream(file.getJarEntry("assets/art-profile/baseline.prof")).use { stream -> stream.readBytes() }

                assertEquals(dexFiles.map { dex -> file.getJarEntry(dex.name).crc.toInt() }, profiles.map { profile -> profile.checksum })
                assertContentEquals(encoded, stored, "$compression")
            }
        }
    }

    @Test
    fun `a custom output receives the baseline profile as its last resource`() = runTest {

        val output = RecordingOutput()

        val info = compile(module("declarations"), output, CompileConfig("test.custom.Module")).expect("compiles")

        assertEquals(info.dexFiles + info.resources, output.received)
        assertEquals("assets/art-profile/baseline.prof", output.received.last())
    }

    @Test
    fun `a module that declares a memory and never reads it is unpinned`() = runTest {

        val unread = DexOutput.memory()
        val read = DexOutput.memory()

        compile(UNREAD_MEMORY, unread, CompileConfig("test.unread.Module")).expect("compiles the unread memory")
        compile(module("declarations"), read, CompileConfig("test.read.Module")).expect("compiles the read memory")

        assertEquals(UNPINNED_OFFSET, byteArrayBaseOffset(unread.dexFiles, "Ltest/unread/Module;"))
        assertEquals(ART_BYTE_ARRAY_BASE_OFFSET, byteArrayBaseOffset(read.dexFiles, "Ltest/read/Module;"))
    }

    @Test
    fun `cancelling a compile stops it and writes nothing`() = runTest {

        val output = DexOutput.memory()
        val sealing = CompletableDeferred<Unit>()
        val compilation = DexCompilation(ClassNames(), DexFileProfiler(), BaselineProfileEncoder()) { options ->
            val backend = DexBackend(options)
            moduleCompilation(BlockingBackend(backend, sealing), backend.typePlanner(), backend.linkPlanner())
        }

        val job = launch(Dispatchers.Default) {
            compilation.compile(ModuleInput.Bytes(module("declarations")), output, CompileConfig("test.cancelled.Module"))
        }
        sealing.await()
        job.cancelAndJoin()

        assertTrue(job.isCancelled)
        assertTrue(output.dexFiles.isEmpty() && output.resources.isEmpty())
    }

    private fun module(name: String): ByteArray {

        val stream = checkNotNull(CompileTest::class.java.getResourceAsStream("/modules/$name.wasm")) { "missing $name" }

        return stream.use { input -> input.readBytes() }
    }

    private fun classDefs(dexFiles: List<ByteArray>): List<DexBackedClassDef> {
        return dexFiles.flatMap { bytes -> DexBackedDexFile(Opcodes.forApi(MIN_API), bytes).classes }
    }

    private fun classTypes(dexFiles: List<ByteArray>): Set<String> {
        return classDefs(dexFiles).map { classDef -> classDef.type }.toSet()
    }

    private fun byteArrayBaseOffset(
        dexFiles: List<ByteArray>,
        entry: String,
    ): Long {

        val entryClass = classDefs(dexFiles).single { classDef -> classDef.type == entry }
        val method = entryClass.methods.single { candidate -> candidate.name == "byteArrayBaseOffset" }

        return checkNotNull(method.implementation).instructions.filterIsInstance<WideLiteralInstruction>().single().wideLiteral
    }

    private fun sha256(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes).toHexString()
    }

    private companion object {
        const val MIN_API = 27
        val EMPTY_MODULE = byteArrayOf(0x00, 0x61, 0x73, 0x6D, 0x01, 0x00, 0x00, 0x00)
        val UNREAD_MEMORY = byteArrayOf(0x00, 0x61, 0x73, 0x6D, 0x01, 0x00, 0x00, 0x00, 0x05, 0x03, 0x01, 0x00, 0x01)
    }

    private class RecordingOutput : DexOutput {

        val received = ArrayList<String>()

        override fun dexFile(
            name: String,
            bytes: ByteArray,
        ) {
            received += name
        }

        override fun resource(
            path: String,
            bytes: ByteArray,
        ) {
            received += path
        }
    }

    private class BlockingBackend(
        backend: DexBackend,
        private val sealing: CompletableDeferred<Unit>,
    ) : TargetBackend<DexFragment> by backend {

        override val moduleEmitter: ModuleEmitter<DexFragment> = BlockingEmitter(sealing, backend.moduleEmitter)
    }

    private class BlockingEmitter(
        private val sealing: CompletableDeferred<Unit>,
        private val emitter: ModuleEmitter<DexFragment>,
    ) : ModuleEmitter<DexFragment> {

        override fun typeClasses(
            module: Module,
            types: TypePlan,
        ): Result<StagedCode<DexFragment>, EmissionFailure> {
            return emitter.typeClasses(module, types)
        }

        override fun signatures(plan: ModulePlan): Result<StagedCode<DexFragment>, EmissionFailure> {
            return emitter.signatures(plan)
        }

        override fun entries(
            plan: ModulePlan,
            groups: List<EntryGroup>,
        ): Result<StagedCode<DexFragment>, EmissionFailure> {
            return emitter.entries(plan, groups)
        }

        override suspend fun seal(
            plan: ModulePlan,
            typeClasses: StagedCode<DexFragment>,
            outcomes: FunctionOutcomes<DexFragment>,
            source: SourceFacts,
            executor: ParallelTaskExecutor,
        ): Result<SealedModule, EmissionFailure> {
            sealing.complete(Unit)
            awaitCancellation()
        }
    }
}
