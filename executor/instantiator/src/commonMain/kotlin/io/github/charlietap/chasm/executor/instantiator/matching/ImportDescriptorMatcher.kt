package io.github.charlietap.chasm.executor.instantiator.matching

import com.github.michaelbull.result.Ok
import com.github.michaelbull.result.Result
import io.github.charlietap.chasm.ast.module.Import
import io.github.charlietap.chasm.ast.module.toInt
import io.github.charlietap.chasm.executor.instantiator.context.InstantiationContext
import io.github.charlietap.chasm.runtime.error.ModuleTrapError
import io.github.charlietap.chasm.runtime.ext.function
import io.github.charlietap.chasm.runtime.ext.global
import io.github.charlietap.chasm.runtime.ext.memory
import io.github.charlietap.chasm.runtime.ext.table
import io.github.charlietap.chasm.runtime.instance.ExternalValue

internal typealias ImportDescriptorMatcher = (InstantiationContext, Import.Descriptor, ExternalValue) -> Result<Boolean, ModuleTrapError>

internal fun ImportDescriptorMatcher(
    context: InstantiationContext,
    descriptor: Import.Descriptor,
    externalValue: ExternalValue,
): Result<Boolean, ModuleTrapError> {

    val store = context.store
    val types = context.types
    val matcher = context.importTypeMatcher

    val matches = when (descriptor) {
        is Import.Descriptor.Function ->
            externalValue is ExternalValue.Function &&
                matcher.function(store.function(externalValue.address).rtt, types.rtt(descriptor.typeIndex.toInt()))
        is Import.Descriptor.Table ->
            externalValue is ExternalValue.Table &&
                matcher.table(store.table(externalValue.address).type, types.instantiate(descriptor.type))
        is Import.Descriptor.Memory ->
            externalValue is ExternalValue.Memory &&
                matcher.memory(store.memory(externalValue.address).type, descriptor.type)
        is Import.Descriptor.Global ->
            externalValue is ExternalValue.Global &&
                matcher.global(store.global(externalValue.address).type, types.instantiate(descriptor.type))
        is Import.Descriptor.Tag ->
            externalValue is ExternalValue.Tag &&
                matcher.tag(store.heap.tag(externalValue.address).rtt, types.rtt(descriptor.type.typeIndex.toInt()))
    }

    return Ok(matches)
}
