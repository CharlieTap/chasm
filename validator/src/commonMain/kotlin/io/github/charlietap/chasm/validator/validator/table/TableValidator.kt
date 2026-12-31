package io.github.charlietap.chasm.validator.validator.table

import com.github.michaelbull.result.Result
import com.github.michaelbull.result.binding
import io.github.charlietap.chasm.ast.instruction.Expression
import io.github.charlietap.chasm.ast.module.Table
import io.github.charlietap.chasm.type.table.CanonicalTableType
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.ModuleValidator
import io.github.charlietap.chasm.validator.context.ModuleValidationContext
import io.github.charlietap.chasm.validator.context.scope.Scope
import io.github.charlietap.chasm.validator.context.scope.TableScope
import io.github.charlietap.chasm.validator.error.ModuleValidatorError
import io.github.charlietap.chasm.validator.validator.instruction.ExpressionValidator
import io.github.charlietap.chasm.validator.validator.type.TableTypeValidator
import io.github.charlietap.chasm.validator.validator.type.ValueTypeValidator

internal fun TableValidator(
    context: ModuleValidationContext,
    table: Table,
): Result<Unit, ModuleValidatorError> =
    TableValidator(
        context = context,
        table = table,
        scope = ::TableScope,
        expressionValidator = ::ExpressionValidator,
        referenceTypeValidator = ::ValueTypeValidator,
        typeValidator = ::TableTypeValidator,
    )

internal inline fun TableValidator(
    context: ModuleValidationContext,
    table: Table,
    crossinline scope: Scope<Table>,
    crossinline expressionValidator: ModuleValidator<Expression>,
    crossinline referenceTypeValidator: ModuleValidator<TypeWord>,
    crossinline typeValidator: ModuleValidator<CanonicalTableType>,
): Result<Unit, ModuleValidatorError> = binding {
    typeValidator(context, table.type).bind()

    scope(context, table) { scopedContext ->
        binding {
            expressionValidator(scopedContext, table.initExpression).bind()
            referenceTypeValidator(scopedContext, table.type.referenceType).bind()
        }
    }.bind()
}
