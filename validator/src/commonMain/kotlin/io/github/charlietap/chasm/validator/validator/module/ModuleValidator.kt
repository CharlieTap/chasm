package io.github.charlietap.chasm.validator.validator.module

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.module.DataSegment
import io.github.charlietap.chasm.ast.module.ElementSegment
import io.github.charlietap.chasm.ast.module.Export
import io.github.charlietap.chasm.ast.module.Function
import io.github.charlietap.chasm.ast.module.Global
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.Memory
import io.github.charlietap.chasm.ast.module.Module
import io.github.charlietap.chasm.ast.module.StartFunction
import io.github.charlietap.chasm.ast.module.Table
import io.github.charlietap.chasm.ast.module.Tag
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.validator.data.DataSegmentValidator
import io.github.charlietap.chasm.validator.validator.element.ElementSegmentValidator
import io.github.charlietap.chasm.validator.validator.export.ExportValidator
import io.github.charlietap.chasm.validator.validator.function.FunctionValidator
import io.github.charlietap.chasm.validator.validator.global.GlobalValidator
import io.github.charlietap.chasm.validator.validator.import.ImportValidator
import io.github.charlietap.chasm.validator.validator.memory.MemoryValidator
import io.github.charlietap.chasm.validator.validator.start.StartFunctionValidator
import io.github.charlietap.chasm.validator.validator.table.TableValidator
import io.github.charlietap.chasm.validator.validator.tag.TagValidator
import io.github.charlietap.chasm.validator.validator.type.TypesValidator

internal fun ModuleValidator(
    context: ModuleValidationContext,
    module: Module,
): Result<Unit, ModuleValidatorError> =
    ModuleValidator(
        context = context,
        module = module,
        typesValidator = ::TypesValidator,
        functionValidator = ::FunctionValidator,
        importValidator = ::ImportValidator,
        exportValidator = ::ExportValidator,
        globalValidator = ::GlobalValidator,
        dataSegmentValidator = ::DataSegmentValidator,
        elementSegmentValidator = ::ElementSegmentValidator,
        memoryValidator = ::MemoryValidator,
        startFunctionValidator = ::StartFunctionValidator,
        tableValidator = ::TableValidator,
        tagValidator = ::TagValidator,
    )

internal inline fun ModuleValidator(
    context: ModuleValidationContext,
    module: Module,
    crossinline typesValidator: (ModuleValidationContext) -> Result<Unit, ModuleValidatorError>,
    crossinline functionValidator: ModuleValidator<Function>,
    crossinline importValidator: ModuleValidator<Import>,
    crossinline exportValidator: ModuleValidator<Export>,
    crossinline globalValidator: ModuleValidator<Global>,
    crossinline dataSegmentValidator: ModuleValidator<DataSegment>,
    crossinline elementSegmentValidator: ModuleValidator<ElementSegment>,
    crossinline memoryValidator: ModuleValidator<Memory>,
    crossinline startFunctionValidator: ModuleValidator<StartFunction>,
    crossinline tableValidator: ModuleValidator<Table>,
    crossinline tagValidator: ModuleValidator<Tag>,
): Result<Unit, ModuleValidatorError> = binding {
    typesValidator(context).bind()

    module.apply {
        imports.forEach { import ->
            importValidator(context, import).bind()
        }
        functions.forEach { function ->
            functionValidator(context, function).bind()
        }
        tables.forEach { table ->
            tableValidator(context, table).bind()
        }
        memories.forEach { memory ->
            memoryValidator(context, memory).bind()
        }
        globals.forEach { global ->
            globalValidator(context, global).bind()
        }
        dataSegments.forEach { dataSegment ->
            dataSegmentValidator(context, dataSegment).bind()
        }
        elementSegments.forEach { segment ->
            elementSegmentValidator(context, segment).bind()
        }
        exports.forEach { export ->
            exportValidator(context, export).bind()
        }
        tags.forEach { tag ->
            tagValidator(context, tag).bind()
        }
        startFunction?.let { function ->
            startFunctionValidator(context, function).bind()
        }
    }
}
