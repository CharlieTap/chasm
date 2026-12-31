package io.github.charlietap.chasm.fixture.runtime.instance

import io.github.charlietap.chasm.fixture.type.table.canonicalTableType
import io.github.charlietap.chasm.runtime.instance.TableInstance
import io.github.charlietap.chasm.type.table.CanonicalTableType

fun tableInstance(
    type: CanonicalTableType = canonicalTableType(),
    elements: LongArray = longArrayOf(),
    maximumElements: Int = TableInstance.declaredMaximumElements(type),
) = TableInstance(
    type = type,
    elements = elements,
    maximumElements = maximumElements,
)
