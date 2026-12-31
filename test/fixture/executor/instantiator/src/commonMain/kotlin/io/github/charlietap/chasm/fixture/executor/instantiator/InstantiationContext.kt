package io.github.charlietap.chasm.fixture.executor.instantiator

import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.ModuleDeclarations
import io.github.charlietap.chasm.executor.instantiator.allocation.data.DataPayloads
import io.github.charlietap.chasm.executor.instantiator.context.InstantiationContext
import io.github.charlietap.chasm.fixture.config.runtimeConfig
import io.github.charlietap.chasm.fixture.runtime.store
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.type.table.ImportTypeMatcher
import io.github.charlietap.chasm.type.table.InstanceTypes

fun instantiationContext(
    store: Store = store(),
    module: ModuleDeclarations = moduleDeclarations(),
    config: RuntimeConfig = runtimeConfig(),
    types: InstanceTypes = store.types.allocate(module.types)!!,
    importTypeMatcher: ImportTypeMatcher = ImportTypeMatcher(store.types),
    instance: ModuleInstance? = null,
    data: DataPayloads = DataPayloads(
        Array(module.dataSegments.size) { index -> module.dataSegments[index].bytes },
    ),
): InstantiationContext = InstantiationContext(
    store = store,
    module = module,
    config = config,
    types = types,
    importTypeMatcher = importTypeMatcher,
    data = data,
    instance = instance,
)
