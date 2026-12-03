package io.github.charlietap.chasm.module

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.fold
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.module.DataSegment
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.FunctionBodyObserver
import io.github.charlietap.chasm.decoder.ModuleDecodeObserver
import io.github.charlietap.chasm.decoder.ParallelWasmModuleDecoder
import io.github.charlietap.chasm.decoder.error.ModuleDecoderError
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.validator.IncrementalWasmModuleValidator

/**
 * Decodes [bytes] and validates the module in the same pass.
 *
 * A malformed binary is always reported as malformed, even when an earlier part of it is
 * also invalid.
 */
@InternalChasmApi
suspend fun WasmModuleFactory(
    config: ModuleConfig,
    bytes: ByteArray,
    taskExecutor: ParallelTaskExecutor,
): Result<Module, ModuleFactoryError> =
    WasmModuleFactory(
        config = config,
        bytes = bytes,
        taskExecutor = taskExecutor,
        decoder = ::ParallelWasmModuleDecoder,
    )

internal suspend fun WasmModuleFactory(
    config: ModuleConfig,
    bytes: ByteArray,
    taskExecutor: ParallelTaskExecutor,
    decoder: ObservedModuleDecoder,
): Result<Module, ModuleFactoryError> {
    val validator = IncrementalWasmModuleValidator(config)

    return decoder(config, bytes, taskExecutor, ValidatingObserver(validator)).fold(
        success = { module ->
            validator.result(module).fold(
                success = { Ok(module) },
                failure = { error -> Err(ModuleFactoryError.Invalid(error)) },
            )
        },
        failure = { error -> Err(ModuleFactoryError.Malformed(error)) },
    )
}

internal typealias ObservedModuleDecoder =
    suspend (ModuleConfig, ByteArray, ParallelTaskExecutor, ModuleDecodeObserver) -> Result<Module, ModuleDecoderError>

private class ValidatingObserver(
    private val validator: IncrementalWasmModuleValidator,
) : ModuleDecodeObserver.Bodies {

    override fun prelude(module: Module, dataCount: UInt?): Boolean {
        return validator.validatePrelude(module, dataCount)
    }

    override fun bodyObserver(): FunctionBodyObserver {
        return FunctionBodyObserver(validator.functionValidator()::validate)
    }

    override fun remainder(dataSegments: List<DataSegment>) {
        validator.validateRemainder(dataSegments)
    }
}
