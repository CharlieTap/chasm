package io.github.charlietap.chasm.compiler.driver

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getError
import com.github.michaelbull.result.getOrThrow
import io.github.charlietap.chasm.ast.module.Uninterpreted
import io.github.charlietap.chasm.config.CustomSection
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.config.pages
import io.github.charlietap.chasm.decoder.ParallelWasmModuleDecoder
import io.github.charlietap.chasm.decoder.WasmFunctionBodyOffsets
import kotlinx.coroutines.runBlocking
import java.nio.file.Files
import java.security.MessageDigest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertIs

class ModuleSourcesTest {

    private val sources = ModuleSources(::ParallelWasmModuleDecoder, compileExecutor, compileDecodePolicy)

    @Test
    fun `a module file that cannot be read is unreadable`() = runBlocking<Unit> {

        val missing = Files.createTempDirectory("sources").resolve("missing.wasm")

        assertIs<SourceFailure.Unreadable>(read(ModuleInput.File(missing)).getError())
    }

    @Test
    fun `bytes that are not a module are undecodable`() = runBlocking<Unit> {

        val garbage = byteArrayOf(1, 2, 3)
        val file = Files.createTempFile("sources", ".wasm").also { path -> Files.write(path, garbage) }

        assertIs<SourceFailure.Undecodable>(read(ModuleInput.Bytes(garbage)).getError())
        assertIs<SourceFailure.Undecodable>(read(ModuleInput.File(file)).getError())
        Files.delete(file)
    }

    @Test
    fun `a module that fails validation is invalid`() = runBlocking<Unit> {
        assertIs<SourceFailure.Invalid>(read(ModuleInput.Bytes(START_OF_MISSING_FUNCTION)).getError())
    }

    @Test
    fun `an invalid body or data segment is invalid with or without instruction offsets`() = runBlocking<Unit> {
        val invalidBody = EMPTY_MODULE + byteArrayOf(0x01, 0x04, 0x01, 0x60, 0x00, 0x00, 0x03, 0x02, 0x01, 0x00, 0x0a, 0x06, 0x01, 0x04, 0x00, 0x41, 0x00, 0x0b)
        val invalidDataSegment = EMPTY_MODULE + byteArrayOf(0x0b, 0x06, 0x01, 0x00, 0x41, 0x00, 0x0b, 0x00)

        listOf(SourceLocationRecording.NONE, SourceLocationRecording.INSTRUCTION_OFFSETS).forEach { recording ->
            assertIs<SourceFailure.Invalid>(sources.read(ModuleInput.Bytes(invalidBody), MemoryLimits(), recording).getError(), "$recording")
            assertIs<SourceFailure.Invalid>(sources.read(ModuleInput.Bytes(invalidDataSegment), MemoryLimits(), recording).getError(), "$recording")
        }
    }

    @Test
    fun `a module whose memory starts above the limit is over the limit`() = runBlocking<Unit> {

        val failure = sources.read(ModuleInput.Bytes(TWO_PAGE_MEMORY), MemoryLimits(linearMemory = 1.pages), SourceLocationRecording.NONE).getError()

        assertIs<SourceFailure.OverLimit>(failure)
        assertEquals("memory 0 starts at 2 pages, above the limit of ${1.pages}", failure.message)
    }

    @Test
    fun `a module with a 64-bit memory or table is unsupported`() = runBlocking<Unit> {

        val memory = read(ModuleInput.Bytes(WIDE_MEMORY)).getError()
        val table = read(ModuleInput.Bytes(WIDE_TABLE)).getError()

        assertEquals(SourceFailure.Unsupported("memory64 is unsupported"), memory)
        assertEquals(SourceFailure.Unsupported("memory64 is unsupported"), table)
    }

    @Test
    fun `a module file has the hash of its bytes`() = runBlocking<Unit> {

        val file = Files.createTempFile("sources", ".wasm").also { path -> Files.write(path, TWO_PAGE_MEMORY) }

        val fromFile = module(read(ModuleInput.File(file)))
        val fromBytes = module(read(ModuleInput.Bytes(TWO_PAGE_MEMORY)))
        Files.delete(file)

        assertEquals(hash(TWO_PAGE_MEMORY), fromFile.hash)
        assertEquals(hash(TWO_PAGE_MEMORY), fromBytes.hash)
    }

    @Test
    fun `a module whose names do not decode is read without them and has the hash of its bytes`() = runBlocking<Unit> {

        val bytes = EMPTY_MODULE + BAD_NAME_SECTION

        assertEquals(hash(bytes), module(read(ModuleInput.Bytes(bytes))).hash)
    }

    @Test
    fun `a module whose names do not decode is read once with its names section uninterpreted`() = runBlocking<Unit> {

        val names = ArrayList<Boolean>()
        val recording = ModuleSources(
            decoder = { config, bytes, executor, observer, policy ->
                names += CustomSection.Name in config.decodedCustomSections
                ParallelWasmModuleDecoder(config, bytes, executor, observer, policy)
            },
            executor = compileExecutor,
            policy = compileDecodePolicy,
        )

        val source = module(recording.read(ModuleInput.Bytes(EMPTY_MODULE + BAD_NAME_SECTION), MemoryLimits(), SourceLocationRecording.NONE))

        assertEquals(listOf(true), names)
        assertIs<Uninterpreted>(source.module.customs.single())
    }

    @Test
    fun `instruction offsets are the ones a separate decode of each body finds`() = runBlocking<Unit> {

        val located = module(sources.read(ModuleInput.Bytes(TWO_FUNCTIONS), MemoryLimits(), SourceLocationRecording.INSTRUCTION_OFFSETS))
        val unlocated = module(read(ModuleInput.Bytes(TWO_FUNCTIONS)))

        val locations = assertIs<SourceLocations.Recorded>(located.locations)
        val expected = WasmFunctionBodyOffsets(ModuleConfig(), TWO_FUNCTIONS)
        assertEquals(expected.size, locations.instructionOffsets.size)
        expected.forEachIndexed { function, offsets ->
            assertContentEquals(offsets, locations.instructionOffsets[function])
        }
        assertIs<SourceLocations.Unrecorded>(unlocated.locations)
    }

    private suspend fun read(input: ModuleInput): Result<SourceModule, SourceFailure> {
        return sources.read(input, MemoryLimits(), SourceLocationRecording.NONE)
    }

    private fun hash(bytes: ByteArray): String {
        return MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { byte -> "%02x".format(byte) }
    }

    private fun module(result: Result<SourceModule, SourceFailure>): SourceModule {
        return result.getOrThrow { failure -> IllegalStateException(failure.message) }
    }

    private companion object {
        val EMPTY_MODULE = byteArrayOf(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00)
        val BAD_NAME_SECTION = byteArrayOf(0x00, 0x09, 0x04, 0x6e, 0x61, 0x6d, 0x65, 0x01, 0x02, 0x05, 0xff.toByte())
        val WIDE_MEMORY = byteArrayOf(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00, 0x05, 0x03, 0x01, 0x04, 0x01)
        val WIDE_TABLE = byteArrayOf(0x00, 0x61, 0x73, 0x6d, 0x01, 0x00, 0x00, 0x00, 0x04, 0x04, 0x01, 0x70, 0x04, 0x01)
        val START_OF_MISSING_FUNCTION = EMPTY_MODULE + byteArrayOf(0x08, 0x01, 0x00)
        val TWO_FUNCTIONS = EMPTY_MODULE + byteArrayOf(
            0x01,
            0x04,
            0x01,
            0x60,
            0x00,
            0x00,
            0x03,
            0x03,
            0x02,
            0x00,
            0x00,
            0x0a,
            0x0f,
            0x02,
            0x05,
            0x00,
            0x01,
            0x01,
            0x01,
            0x0b,
            0x07,
            0x00,
            0x02,
            0x40,
            0x01,
            0x0b,
            0x01,
            0x0b,
        )
        val TWO_PAGE_MEMORY = EMPTY_MODULE + byteArrayOf(0x05, 0x03, 0x01, 0x00, 0x02)
    }
}
