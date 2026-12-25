package io.github.charlietap.chasm.compiled

import android.os.Build
import com.github.michaelbull.result.getOrElse
import dalvik.system.InMemoryDexClassLoader
import io.github.charlietap.chasm.ast.module.typeResolver
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.compiled.format.moduleResource
import io.github.charlietap.chasm.compiled.internal.AttributeFileKeyReader
import io.github.charlietap.chasm.compiled.internal.DexInputOpener
import io.github.charlietap.chasm.compiled.internal.FileKeyReader
import io.github.charlietap.chasm.compiled.internal.JarInputOpener
import io.github.charlietap.chasm.compiled.internal.StoredEntryMapper
import io.github.charlietap.chasm.compiler.backend.dex.DexOptions
import io.github.charlietap.chasm.compiler.backend.dex.abi.ART_BYTE_ARRAY_BASE_OFFSET
import io.github.charlietap.chasm.compiler.driver.SourceLocations
import io.github.charlietap.chasm.compiler.driver.compileExecutor
import io.github.charlietap.chasm.compiler.frontend.ModuleCompiler
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.dex.CompileConfig
import io.github.charlietap.chasm.dex.DexCompression
import io.github.charlietap.chasm.dex.DexOutput
import io.github.charlietap.chasm.dex.compile
import io.github.charlietap.chasm.embedding.error.ExecutionError
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.instance
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.expect
import io.github.charlietap.chasm.embedding.value.NumberValue.I32
import io.github.charlietap.chasm.embedding.value.NumberValue.I64
import io.github.charlietap.chasm.parallel.coroutines.CallerParticipatingParallelTaskExecutor
import io.github.charlietap.chasm.validator.WasmModuleValidator
import io.github.charlietap.dexter.DexterOptions
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.util.jar.JarEntry
import java.util.jar.JarFile
import java.util.jar.JarOutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertNull
import kotlin.test.assertTrue
import io.github.charlietap.chasm.ast.module.Module as WasmModule

class DexInputTest {

    private val directory: Path = Files.createTempDirectory("dex-input")

    @AfterTest
    fun cleanUp() {
        directory.toFile().deleteRecursively()
    }

    @Test
    fun aDexFileOutsideTheClassesRunIsNotLoaded() {

        val compiled = directory.resolve("module")
        val className = dexClassName()
        val outsider = dexClassName()
        compileInto(DexOutput.directory(compiled), className)
        Files.write(compiled.resolve("classes3.dex"), dexOutput(resourceBytes(ADD), outsider).dexFiles.single())

        assertEquals(LOADED, load(module(DexInput.directory(compiled), className).expect("loads the run")))
        assertRejected<CompiledModuleError.Malformed>("class $outsider was not found", module(DexInput.directory(compiled), outsider))
    }

    @Test
    fun an_entry_class_the_parent_already_defines_is_malformed() {

        val className = "io.github.charlietap.chasm.compiled.ShadowedEntry"
        val output = dexOutput(resourceBytes(ADD), className)

        val result = module(DexInput.memory(output.dexFiles, output.resources), className)

        assertRejected<CompiledModuleError.Malformed>("$className is already defined by the runtime's class loader", result)
        assertNull(System.getProperty("io.github.charlietap.chasm.compiled.ShadowedEntry.initialised"))
    }

    @Test
    fun a_helper_class_the_parent_also_defines_fails_the_first_instantiation_before_its_initialiser_runs() {

        val className = "io.github.charlietap.chasm.compiled.ShadowedCode"
        val output = dexOutput(resourceBytes(PATCH), className, TRACED)
        val loaded = module(DexInput.memory(output.dexFiles, output.resources), className).expect("loads")

        val result = runBlocking { instance(store(loaded), loaded) }

        val message = "class $className\$Code0 of the module is missing from the input, does not link, or is defined by another class loader"
        assertEquals(ChasmResult.Error(ExecutionError.Unsupported(message)), result)
        assertNull(System.getProperty("io.github.charlietap.chasm.compiled.ShadowedCode\$Code0.initialised"))
    }

    @Test
    fun a_signature_interface_the_parent_defines_fails_the_first_instantiation() {

        val className = "io.github.charlietap.chasm.compiled.ShadowedSignature"
        val output = dexOutput(resourceBytes(PATCH), className, RuntimeConfig(stacktraces = true, interrupts = true))
        val loaded = module(DexInput.memory(output.dexFiles, output.resources), className).expect("loads")

        val result = runBlocking { instance(store(loaded), loaded) }

        val message = "class $className\$Sig0 of the module is missing from the input, does not link, or is defined by another class loader"
        assertEquals(ChasmResult.Error(ExecutionError.Unsupported(message)), result)
    }

    @Test
    fun a_dex_file_missing_from_the_input_fails_the_first_instantiation() {

        val className = dexClassName()
        val wasm = decode(resourceBytes(SPLIT_METADATA))
        val options = DexOptions(entryClass = className, runtime = RuntimeConfig(), byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET, dexterLimits = TINY_POOLS)
        val dex = lowerDex(wasm, frontend(wasm), options, SourceLocations.Unrecorded, compileExecutor)
        assertTrue(dex.dex.size > MIN_SPLIT_FILES, "${dex.dex.size} DEX files")
        val loaded = dex.dex.indices.reversed().firstNotNullOf { dropped ->
            val files = dex.dex.filterIndexed { index, _ -> index != dropped }
            module(DexInput.memory(files, dex.resources), className) as? ChasmResult.Success<Module>
        }.result

        val result = runBlocking { instance(store(loaded), loaded) }

        val error = assertIs<ExecutionError.Unsupported>(assertIs<ChasmResult.Error<*>>(result).error)
        assertTrue("of the module is missing from the input, does not link, or is defined by another class loader" in error.message, error.message)
    }

    @Test
    fun mutatingMemoryInputArraysBeforeModuleChangesNothing() {

        val className = dexClassName()
        val output = dexOutput(resourceBytes(DATA), className)
        val input = DexInput.memory(output.dexFiles, output.resources)

        output.dexFiles.forEach { bytes -> bytes.fill(0) }
        output.resources.values.forEach { bytes -> bytes.fill(0) }

        assertEquals(LOADED, load(module(input, className).expect("loads")))
    }

    @Test
    fun a_module_without_its_module_resource_is_malformed() {

        val className = dexClassName()
        val output = dexOutput(resourceBytes(DATA), className)

        val result = module(DexInput.memory(output.dexFiles), className)

        assertRejected<CompiledModuleError.Malformed>("resource ${moduleResource(className.replace('.', '/'))} is missing", result)
    }

    @Test
    fun memoryDexLoads() {

        val className = dexClassName()
        val output = dexOutput(resourceBytes(DATA), className)

        assertEquals(LOADED, load(module(DexInput.memory(output.dexFiles, output.resources), className).expect("loads")))
    }

    @Test
    fun aDirectoryLoadsWithItsData() {

        val compiled = directory.resolve("module")
        val className = dexClassName()
        compileInto(DexOutput.directory(compiled), className)

        assertTrue(Files.isRegularFile(compiled.resolve(moduleResource(className.replace('.', '/')))))
        assertEquals(LOADED, load(module(DexInput.directory(compiled), className).expect("loads")))
    }

    @Test
    fun aJarLoads() {

        val jar = directory.resolve("module.jar")
        val className = dexClassName()
        compileInto(DexOutput.jar(jar), className)

        assertEquals(LOADED, load(module(DexInput.jar(jar), className).expect("loads")))
    }

    @Test
    fun a_jar_with_deflated_dex_files_loads() {

        val jar = directory.resolve("module.jar")
        val className = dexClassName()
        compileInto(DexOutput.jar(jar, DexCompression.DEFLATE), className)

        val method = JarFile(jar.toFile()).use { compiled -> compiled.getJarEntry("classes.dex").method }

        assertEquals(ZipEntry.DEFLATED, method)
        assertEquals(LOADED, load(module(DexInput.jar(jar), className).expect("loads")))
    }

    @Test
    fun a_jar_module_loads_with_its_module_resource_stored() {

        val jar = directory.resolve("module.jar")
        val className = dexClassName()
        compileInto(DexOutput.jar(jar), className)

        val method = JarFile(jar.toFile()).use { compiled -> compiled.getJarEntry(moduleResource(className.replace('.', '/'))).method }

        assertEquals(ZipEntry.STORED, method)
        assertEquals(LOADED, load(module(DexInput.jar(jar), className).expect("loads")))
    }

    @Test
    fun a_jar_whose_module_resource_comes_from_another_module_with_the_same_class_name_is_malformed() {

        val jar = directory.resolve("module.jar")
        val swapped = directory.resolve("swapped.jar")
        val className = dexClassName()
        compileInto(DexOutput.jar(jar), className)
        val other = dexOutput(resourceBytes(ADD), className)
        JarFile(jar.toFile()).use { compiled ->
            JarOutputStream(Files.newOutputStream(swapped)).use { output ->
                compiled.entries().asSequence().forEach { entry ->
                    val bytes = if (entry.name == moduleResource(className.replace('.', '/'))) {
                        other.resources.getValue(moduleResource(className.replace('.', '/')))
                    } else {
                        compiled.getInputStream(entry).use { input -> input.readBytes() }
                    }
                    val copy = JarEntry(entry.name)
                    if (entry.method == ZipEntry.STORED) {
                        copy.method = ZipEntry.STORED
                        copy.size = bytes.size.toLong()
                        copy.compressedSize = bytes.size.toLong()
                        copy.crc = CRC32().apply { update(bytes) }.value
                    }
                    output.putNextEntry(copy)
                    output.write(bytes)
                    output.closeEntry()
                }
            }
        }
        swapped.toFile().setReadOnly()

        assertRejected<CompiledModuleError.Malformed>("resource ${moduleResource(className.replace('.', '/'))} belongs to another build of the module", module(DexInput.jar(swapped), className))
    }

    @Test
    fun a_module_with_a_passive_data_segment_after_an_active_one_loads_from_a_jar() {

        val jar = directory.resolve("module.jar")
        val className = dexClassName()
        runBlocking { compile(resourceBytes("modules/data_passive_after_active.wasm"), DexOutput.jar(jar), CompileConfig(className)) }
            .expect("compiles")

        val module = module(DexInput.jar(jar), className).expect("loads")
        val instance = runBlocking { instance(store(module), module) }.expect("instantiates")

        assertEquals(listOf(I32(100)), function(instance, "read_passive")().expect("read_passive"))
    }

    @Test
    fun a_jar_replaced_while_it_is_opened_is_unreadable() {

        val jar = directory.resolve("module.jar")
        val replacement = directory.resolve("replacement.jar")
        val className = dexClassName()
        compileInto(DexOutput.jar(jar), className)
        Files.copy(jar, replacement)
        replacement.toFile().setReadOnly()
        val opener = DexInputOpener(CompiledModule::class.java.classLoader, Build.VERSION.SDK_INT, JarInputOpener(ReplacingFileKeyReader(replacement), StoredEntryMapper()))

        val result = opener.open(DexInput.jar(jar))

        assertRejected<CompiledModuleError.Unreadable>("the jar at $jar was replaced while it was opened", result)
    }

    @Test
    fun a_jar_without_a_file_identity_is_unreadable() {

        val jar = directory.resolve("module.jar")
        val className = dexClassName()
        compileInto(DexOutput.jar(jar), className)
        jar.toFile().setReadOnly()
        val opener = DexInputOpener(CompiledModule::class.java.classLoader, Build.VERSION.SDK_INT, JarInputOpener(MissingFileKeyReader(), StoredEntryMapper()))

        val result = opener.open(DexInput.jar(jar))

        assertRejected<CompiledModuleError.Unreadable>("the jar at $jar has no file identity to detect its replacement", result)
    }

    @Test
    fun a_writable_dex_file_is_unreadable_on_api_34() {

        assumeTrue(Build.VERSION.SDK_INT >= READ_ONLY_DEX_SDK)
        val compiled = directory.resolve("module")
        val className = dexClassName()
        compileInto(DexOutput.directory(compiled), className)
        val dexFile = compiled.resolve("classes.dex").toFile()
        assertTrue(dexFile.setWritable(true))

        assertRejected<CompiledModuleError.Unreadable>("$dexFile is writable", module(DexInput.directory(compiled), className))
    }

    @Test
    fun a_missing_directory_is_unreadable() {

        val missing = directory.resolve("missing")

        val result = module(DexInput.directory(missing), dexClassName())

        assertRejected<CompiledModuleError.Unreadable>("$missing cannot be read", result)
    }

    @Test
    fun anEmptyDirectoryIsMalformed() {

        val empty = Files.createDirectory(directory.resolve("empty"))

        assertRejected<CompiledModuleError.Malformed>("$empty holds no classes.dex", module(DexInput.directory(empty), dexClassName()))
    }

    @Test
    fun another_byte_array_offset_is_incompatible() {

        val className = dexClassName()
        val dexFiles = lowerWithOffset(resourceBytes(DATA), className, OTHER_BYTE_ARRAY_BASE)

        val result = module(DexInput.memory(dexFiles.dex, dexFiles.resources), className)

        assertRejected<CompiledModuleError.Incompatible>("the module reads byte arrays at offset $OTHER_BYTE_ARRAY_BASE but this VM keeps them at", result)
    }

    @Test
    fun aModuleWhoseMetadataSpansSeveralDexFilesLoads() {

        val className = dexClassName()
        val bytes = resourceBytes(SPLIT_METADATA)
        val wasm = decode(bytes)
        val options = DexOptions(entryClass = className, runtime = RuntimeConfig(), byteArrayBaseOffset = ART_BYTE_ARRAY_BASE_OFFSET, dexterLimits = TINY_POOLS)
        val dex = lowerDex(wasm, frontend(wasm), options, SourceLocations.Unrecorded, compileExecutor)

        val loaded = module(DexInput.memory(dex.dex, dex.resources), className).expect("loads")
        val instance = runBlocking { instance(store(loaded), loaded) }.expect("instantiates")

        assertTrue(dex.dex.size > MIN_SPLIT_FILES, "${dex.dex.size} DEX files")
        assertEquals(listOf(I64(SPLIT_POINT)), function(instance, "point")(listOf(I32(2), I64(10))).expect("point"))
        assertEquals(listOf(I32(SPLIT_FIXED)), function(instance, "fixed")(listOf(I32(5))).expect("fixed"))
    }

    @Test
    fun aModuleLoadsIntoTwoStores() {

        val module = dexModule(DATA_MODULE)

        assertEquals(LOADED, load(module, store(module)))
        assertEquals(LOADED, load(module, store(module)))
    }

    @Test
    fun twoModulesWithTheSameClassNameLoadSideBySide() {

        val className = dexClassName()
        val first = dexOutput(resourceBytes(DATA), className)
        val second = dexOutput(resourceBytes(DATA), className)
        val firstModule = module(DexInput.memory(first.dexFiles, first.resources), className).expect("loads the first")
        val secondModule = module(DexInput.memory(second.dexFiles, second.resources), className).expect("loads the second")

        assertEquals(LOADED, load(firstModule))
        assertEquals(LOADED, load(secondModule))

        val shared = store(firstModule)
        runBlocking { instance(shared, firstModule) }.expect("instantiates the first")
        val result = runBlocking { instance(shared, secondModule) }
        assertIs<ExecutionError.Unlinkable>(assertIs<ChasmResult.Error<*>>(result).error)
    }

    @Test
    fun aCallersInMemoryLoaderHasNoData() {

        val className = dexClassName()
        val output = dexOutput(resourceBytes(DATA), className)
        val buffers = Array(output.dexFiles.size) { index -> ByteBuffer.wrap(output.dexFiles[index]) }
        val loader = InMemoryDexClassLoader(buffers, CompiledModule::class.java.classLoader)

        assertRejected<CompiledModuleError.Malformed>("resource ${moduleResource(className.replace('.', '/'))} is missing", module(loader, className))
    }

    private fun compileInto(
        output: DexOutput,
        className: String,
    ) {
        runBlocking { compile(resourceBytes(DATA), output, CompileConfig(className)) }.expect("compiles")
    }

    private fun load(
        module: Module,
        store: Store = store(module),
    ): Int {

        val instance = runBlocking { instance(store, module) }.expect("instantiates")

        return (function(instance, "load")().expect("load").single() as I32).value
    }

    private inline fun <reified E : CompiledModuleError> assertRejected(
        reason: String,
        result: ChasmResult<*, CompiledModuleError>,
    ) {

        val error = assertIs<E>(assertIs<ChasmResult.Error<CompiledModuleError>>(result).error)

        assertTrue(error.message.contains(reason), error.message)
    }

    private fun lowerWithOffset(
        bytes: ByteArray,
        className: String,
        offset: Long,
    ): LoweredDex {

        val module = decode(bytes)
        val code = frontend(module)
        val executor = CallerParticipatingParallelTaskExecutor(Dispatchers.Default, LOWERING_WORKERS)
        val options = DexOptions(entryClass = className, runtime = RuntimeConfig(), byteArrayBaseOffset = offset)

        return lowerDex(module, code, options, SourceLocations.Unrecorded, executor)
    }

    private fun decode(bytes: ByteArray): WasmModule {

        val config = ModuleConfig()
        val decoded = WasmModuleDecoder(config, bytes).getOrElse { failure -> error("$failure") }

        return WasmModuleValidator(config, decoded).getOrElse { failure -> error("$failure") }
    }

    private fun frontend(module: WasmModule): CirModule {
        return ModuleCompiler(module, module.typeResolver(), recordProvenance = false, devirtualiseIndirectCalls = false)
            .getOrElse { failure -> error("$failure") }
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

    private companion object {
        const val ADD = "modules/add.wasm"
        const val DATA = "modules/data_segment.wasm"
        const val DATA_MODULE = "data_segment"
        const val PATCH = "modules/patch.wasm"
        const val LOADED = 42
        const val READ_ONLY_DEX_SDK = 34
        const val OTHER_BYTE_ARRAY_BASE = 16L
        const val LOWERING_WORKERS = 2
        const val SPLIT_METADATA = "modules/split_metadata.wasm"
        const val SPLIT_POINT = 13L
        const val SPLIT_FIXED = 8
        const val MIN_SPLIT_FILES = 3
        val TRACED = RuntimeConfig(stacktraces = true)
        val TINY_POOLS: DexterOptions.() -> Unit = {
            maxStrings = 72
            maxTypes = 32
            maxFieldReferences = 32
            maxMethodReferences = 32
        }
    }
}
