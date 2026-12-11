package io.github.charlietap.chasm.compiler.driver

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.DataSegment
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.config.Bytes
import io.github.charlietap.chasm.config.CustomSection
import io.github.charlietap.chasm.config.MemoryLimits
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.FunctionBodyObserver
import io.github.charlietap.chasm.decoder.LocatedFunctionBodyObserver
import io.github.charlietap.chasm.decoder.ModuleDecodeObserver
import io.github.charlietap.chasm.decoder.error.ModuleDecoderError
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelismPolicy
import io.github.charlietap.chasm.type.AddressType
import io.github.charlietap.chasm.validator.IncrementalWasmModuleValidator
import java.io.IOException
import java.nio.file.Files
import java.security.MessageDigest

@InternalChasmApi
typealias ObservedModuleDecoder = suspend (ModuleConfig, ByteArray, ParallelTaskExecutor, ModuleDecodeObserver, ParallelismPolicy) -> Result<Module, ModuleDecoderError>

@InternalChasmApi
class ModuleSources(
    private val decoder: ObservedModuleDecoder,
    private val executor: ParallelTaskExecutor,
    private val policy: ParallelismPolicy,
) {

    suspend fun read(
        input: ModuleInput,
        limits: MemoryLimits,
        locations: SourceLocationRecording,
    ): Result<SourceModule, SourceFailure> {

        val binary = when (input) {
            is ModuleInput.Bytes -> input.bytes
            is ModuleInput.File -> try {
                Files.readAllBytes(input.path)
            } catch (failure: IOException) {
                return Err(SourceFailure.Unreadable("cannot read ${input.path}: ${failure.message}"))
            }
        }
        val read = read(ModuleConfig(decodedCustomSections = setOf(CustomSection.Name)), binary, locations).getOrElse { failure -> return Err(failure) }
        val module = read.module
        exceededLimit(module, limits)?.let { reason -> return Err(SourceFailure.OverLimit(reason)) }

        if (usesMemory64(module)) {
            return Err(SourceFailure.Unsupported("memory64 is unsupported"))
        }

        return Ok(SourceModule(module, read.locations) { MessageDigest.getInstance(HASH_ALGORITHM).digest(binary).toHexString() })
    }

    private suspend fun read(
        config: ModuleConfig,
        binary: ByteArray,
        locations: SourceLocationRecording,
    ): Result<ReadModule, SourceFailure> {

        val validator = IncrementalWasmModuleValidator(config)

        return when (locations) {
            SourceLocationRecording.NONE -> read(config, binary, validator, ValidatingObserver(validator))
            SourceLocationRecording.INSTRUCTION_OFFSETS -> read(config, binary, validator, LocatingObserver(validator))
        }
    }

    private suspend fun <O> read(
        config: ModuleConfig,
        binary: ByteArray,
        validator: IncrementalWasmModuleValidator,
        observer: O,
    ): Result<ReadModule, SourceFailure> where O : ModuleDecodeObserver, O : SourceLocator {

        val module = decoder(config, binary, executor, observer, policy).getOrElse { failure ->
            return Err(SourceFailure.Undecodable(failure.toString()))
        }
        validator.result(module).getOrElse { failure ->
            return Err(SourceFailure.Invalid(failure.toString()))
        }

        return Ok(ReadModule(module, observer.locations(module)))
    }

    private companion object {
        const val HASH_ALGORITHM = "SHA-256"
    }
}

@InternalChasmApi
enum class SourceLocationRecording {
    NONE,
    INSTRUCTION_OFFSETS,
}

private class ReadModule(
    val module: Module,
    val locations: SourceLocations,
)

private interface SourceLocator {

    fun locations(module: Module): SourceLocations
}

private class ValidatingObserver(
    private val validator: IncrementalWasmModuleValidator,
) : ModuleDecodeObserver.Bodies,
    SourceLocator {

    override fun prelude(
        module: Module,
        dataCount: UInt?,
    ): Boolean {
        return validator.validatePrelude(module, dataCount)
    }

    override fun bodyObserver(): FunctionBodyObserver {
        return FunctionBodyObserver(validator.functionValidator()::validate)
    }

    override fun remainder(dataSegments: List<DataSegment>) {
        validator.validateRemainder(dataSegments)
    }

    override fun locations(module: Module): SourceLocations {
        return SourceLocations.Unrecorded
    }
}

private class LocatingObserver(
    private val validator: IncrementalWasmModuleValidator,
) : ModuleDecodeObserver.LocatedBodies,
    SourceLocator {

    private var instructionOffsets: Array<IntArray?>? = null

    override fun prelude(
        module: Module,
        dataCount: UInt?,
    ): Boolean {

        instructionOffsets = arrayOfNulls(module.functions.size)

        return validator.validatePrelude(module, dataCount)
    }

    override fun bodyObserver(): LocatedFunctionBodyObserver {

        val functions = validator.functionValidator()
        val offsets = checkNotNull(instructionOffsets) { "function bodies are located after the prelude" }

        return LocatedFunctionBodyObserver { bodyIndex, locals, body, bodyOffsets ->
            offsets[bodyIndex] = bodyOffsets
            functions.validate(bodyIndex, locals, body)
        }
    }

    override fun remainder(dataSegments: List<DataSegment>) {
        validator.validateRemainder(dataSegments)
    }

    override fun locations(module: Module): SourceLocations {

        val offsets = instructionOffsets ?: return SourceLocations.Unrecorded

        return SourceLocations.Recorded(Array(module.functions.size) { function -> checkNotNull(offsets[function]) { "function $function was read without its instruction offsets" } })
    }
}

private fun exceededLimit(
    module: Module,
    limits: MemoryLimits,
): String? {

    val linearMemory = limits.linearMemory
    val tables = limits.tables

    module.memories.forEachIndexed { index, memory ->
        val pages = memory.type.limits.min
        if (linearMemory != null && pages > (linearMemory.value / Bytes.PAGE).toULong()) {
            return "memory $index starts at $pages pages, above the limit of $linearMemory"
        }
    }

    module.tables.forEachIndexed { index, table ->
        val elements = table.type.limits.min
        if (tables != null && elements > (tables.value / TABLE_ELEMENT_BYTES).toULong()) {
            return "table $index starts at $elements elements, above the limit of $tables"
        }
    }

    return null
}

private fun usesMemory64(module: Module): Boolean {

    val memoryAddressTypes = module.imports.mapNotNull { import -> (import.descriptor as? Import.Descriptor.Memory)?.type?.addressType } +
        module.memories.map { memory -> memory.type.addressType }
    val tableAddressTypes = module.imports.mapNotNull { import -> (import.descriptor as? Import.Descriptor.Table)?.type?.addressType } +
        module.tables.map { table -> table.type.addressType }

    return (memoryAddressTypes + tableAddressTypes).any { addressType -> addressType == AddressType.I64 }
}

private const val TABLE_ELEMENT_BYTES = 8L
