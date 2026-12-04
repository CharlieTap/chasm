package io.github.charlietap.chasm.compiled.internal.instantiation

import io.github.charlietap.chasm.compiled.internal.InstantiationPlan
import io.github.charlietap.chasm.compiled.internal.ModuleInterface
import io.github.charlietap.chasm.config.RuntimeConfig
import io.github.charlietap.chasm.declarations.ModuleTypeResolver
import io.github.charlietap.chasm.runtime.instance.ModuleInstance
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.runtime.type.RuntimeTypeMap

internal class InstantiationScope(
    val config: RuntimeConfig,
    val store: Store,
    val instance: ModuleInstance,
    val runtimeTypes: RuntimeTypeMap,
    val declared: ModuleInterface,
    val plan: InstantiationPlan,
    val types: ModuleTypeResolver,
)
