package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.host.HostParameters
import io.github.charlietap.chasm.host.HostResults
import io.github.charlietap.chasm.host.HostStack
import io.github.charlietap.chasm.runtime.error.InvocationError
import io.github.charlietap.chasm.runtime.exception.InvocationException
import io.github.charlietap.chasm.runtime.host.RawHostFunction
import io.github.charlietap.chasm.runtime.host.RawHostModuleInstance
import io.github.charlietap.chasm.runtime.host.RawHostResources
import io.github.charlietap.chasm.type.FunctionType

internal abstract class ObjectLaneHostFunction(
    private val type: FunctionType,
    private val resultChecks: Array<ReferenceCheck?>,
) : RawHostFunction {

    fun checkResults(references: Array<Any?>) {
        for (index in resultChecks.indices) {
            val check = resultChecks[index]
            if (check != null && !check.accepts(references[index])) {
                throw InvocationException(InvocationError.HostFunctionInconsistentWithType(type.results.types[index], null))
            }
        }
    }

    abstract fun call(
        stack: LongArray,
        references: Array<Any?>,
        parameters: Int,
        results: Int,
        caller: RawHostModuleInstance,
        resources: RawHostResources,
    )

    context(stack: HostStack, caller: RawHostModuleInstance, resources: RawHostResources)
    override fun invoke(
        parameters: HostParameters,
        results: HostResults,
    ) {
        throw UnsupportedOperationException("compiled host functions are entered through the object lane")
    }
}
