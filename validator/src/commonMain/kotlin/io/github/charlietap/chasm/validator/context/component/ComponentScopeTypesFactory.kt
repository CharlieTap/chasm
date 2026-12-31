package io.github.charlietap.chasm.validator.context.component

import io.github.charlietap.chasm.type.component.ComponentScopeTypes
import io.github.charlietap.chasm.validator.type.component.ComponentTypeEntry
import io.github.charlietap.chasm.validator.type.component.ComponentValueEntry

internal fun ComponentScopeTypesFactory(
    frame: ComponentValidationFrame,
): ComponentScopeTypes = ComponentScopeTypes(
    type = frame.componentType(),
    coreTypes = frame.coreTypes.toList(),
    coreFunctions = frame.coreFunctions.toList(),
    coreTables = frame.coreTables.toList(),
    coreMemories = frame.coreMemories.toList(),
    coreGlobals = frame.coreGlobals.toList(),
    coreTags = frame.coreTags.toList(),
    coreModules = frame.coreModules.toList(),
    coreInstances = frame.coreInstances.toList(),
    types = frame.types.map(ComponentTypeEntry::definition),
    functions = frame.functions.toList(),
    values = frame.values.map(ComponentValueEntry::type),
    components = frame.components.toList(),
    instances = frame.instances.toList(),
    localResourceRepresentations = frame.localResourceRepresentations.toMap(),
    canonicalAbi = frame.canonicalAbi.toList(),
)
