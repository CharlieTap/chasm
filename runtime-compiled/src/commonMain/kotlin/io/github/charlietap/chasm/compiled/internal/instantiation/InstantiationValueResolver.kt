package io.github.charlietap.chasm.compiled.internal.instantiation

import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.compiled.format.ValueSource
import io.github.charlietap.chasm.executor.instantiator.ConstantExpressionEvaluator
import io.github.charlietap.chasm.runtime.encoder.RV_SHIFT_BITS
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_FUNCTION
import io.github.charlietap.chasm.runtime.error.InvocationError
import io.github.charlietap.chasm.runtime.ext.global

internal class InstantiationValueResolver(
    private val evaluator: ConstantExpressionEvaluator,
) {

    fun resolve(
        scope: InstantiationScope,
        source: ValueSource,
    ): Result<Long, InvocationError> {
        return when (source) {
            is ValueSource.Bits -> Ok(source.bits)
            is ValueSource.Function -> {
                val address = scope.instance.functionAddresses[source.index].address
                Ok((address.toLong() shl RV_SHIFT_BITS) or RV_TYPE_FUNCTION)
            }
            is ValueSource.Global -> {
                val address = scope.instance.globalAddresses[source.index]
                Ok(scope.store.global(address).value)
            }
            is ValueSource.Program -> evaluator(scope.store, scope.instance, scope.types, scope.plan.programs[source.index])
        }
    }
}
