package io.github.charlietap.chasm.executor.instantiator.context

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.executor.instantiator.allocation.data.DataPayloads
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.type.table.ImportTypeMatcher
import io.github.charlietap.chasm.type.table.InstanceTypes

@InternalChasmApi
data class InstantiationContext(
    val config: RuntimeConfig,
    val store: Store,
    val module: ModuleDeclarations,
    val types: InstanceTypes,
    val data: DataPayloads,
    var instance: ModuleInstance? = null,
) {
    val importTypeMatcher = ImportTypeMatcher(store.types)
}
