package io.github.charlietap.chasm.validator

import com.github.michaelbull.result.Err
import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import com.github.michaelbull.result.fold
import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.module.DataSegment
import io.github.charlietap.chasm.ast.module.Function
import io.github.charlietap.chasm.ast.module.Local
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.parallel.EarliestFailure
import io.github.charlietap.chasm.validator.context.ImmutableModuleValidationContext
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidationException
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.validator.function.FunctionValidator
import io.github.charlietap.chasm.validator.validator.module.ModulePreludeValidator
import io.github.charlietap.chasm.validator.validator.module.ModuleRemainderValidator

@InternalChasmApi
class IncrementalWasmModuleValidator(
    private val config: ModuleConfig,
) {

    private var validatedPrelude: ValidatedPrelude? = null
    private var prelude: Result<Unit, ModuleValidatorError> = Ok(Unit)
    private var remainder: Result<Unit, ModuleValidatorError> = Ok(Unit)
    private val invalidBodies = EarliestFailure<ModuleValidatorError>()

    fun validatePrelude(
        module: Module,
        dataCount: UInt?,
    ): Boolean {

        val context = ModuleValidationContext(ImmutableModuleValidationContext(config, module, dataCount), 0)
        validatedPrelude = ValidatedPrelude(module, context)
        prelude = validating { ModulePreludeValidator(context, module) }

        return prelude.isOk
    }

    fun functionValidator(): IncrementalFunctionValidator {

        val validated = checkNotNull(validatedPrelude) { "function bodies are validated after the prelude" }

        return IncrementalFunctionValidator(
            context = ModuleValidationContext(validated.context.immutableContext, validated.context.definedTypesValidated),
            functions = validated.module.functions,
            invalidBodies = invalidBodies,
        )
    }

    fun validateRemainder(dataSegments: List<DataSegment>) {

        val validated = checkNotNull(validatedPrelude) { "the remainder is validated after the prelude" }

        remainder = validating { ModuleRemainderValidator(validated.context, validated.module, dataSegments) }
    }

    fun result(module: Module): Result<Unit, ModuleValidatorError> {

        if (validatedPrelude == null) {
            return validateSerially(module)
        }

        val result = when {
            prelude.isErr -> prelude
            else -> invalidBodies.error?.let { error -> Err(error) } ?: remainder
        }

        return if (result.isErr && module.dataSegments.isNotEmpty()) validateSerially(module) else result
    }

    private fun validateSerially(module: Module): Result<Unit, ModuleValidatorError> {
        return WasmModuleValidator(config, module).fold(success = { Ok(Unit) }, failure = ::Err)
    }
}

@InternalChasmApi
class IncrementalFunctionValidator internal constructor(
    private val context: ModuleValidationContext,
    private val functions: List<Function>,
    private val invalidBodies: EarliestFailure<ModuleValidatorError>,
) {

    fun validate(
        bodyIndex: Int,
        locals: List<Local>,
        body: Expression,
    ) {

        if (invalidBodies.isBeyond(bodyIndex)) {
            return
        }

        val declared = functions[bodyIndex]
        val function = Function(declared.idx, declared.typeIndex, locals, body)
        val result = try {
            FunctionValidator(context, function)
        } catch (exception: ModuleValidationException) {
            Err(exception.error)
        }
        result.fold(
            success = {},
            failure = { error -> invalidBodies.report(bodyIndex, error) },
        )
    }
}

private class ValidatedPrelude(
    val module: Module,
    val context: ModuleValidationContext,
)

private inline fun validating(
    block: () -> Result<Unit, ModuleValidatorError>,
): Result<Unit, ModuleValidatorError> = try {
    block()
} catch (exception: ModuleValidationException) {
    Err(exception.error)
}
