package io.github.charlietap.chasm.validator.context

import io.github.charlietap.chasm.type.table.TypeWord

internal interface ElementSegmentContext {
    var elementSegmentType: TypeWord?
}

internal class ElementSegmentContextImpl(
    override var elementSegmentType: TypeWord? = null,
) : ElementSegmentContext
