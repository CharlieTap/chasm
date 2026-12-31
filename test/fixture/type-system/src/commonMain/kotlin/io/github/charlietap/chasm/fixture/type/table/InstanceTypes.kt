package io.github.charlietap.chasm.fixture.type.table

import io.github.charlietap.chasm.type.table.InstanceTypes
import io.github.charlietap.chasm.type.table.ModuleTypes

fun instanceTypes(
    types: ModuleTypes = moduleTypes(),
    rtts: IntArray = IntArray(types.types.size) { id -> id },
) = InstanceTypes(
    types = types,
    rtts = rtts,
)
