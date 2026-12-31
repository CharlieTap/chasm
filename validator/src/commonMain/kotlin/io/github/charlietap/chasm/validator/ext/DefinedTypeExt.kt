package io.github.charlietap.chasm.validator.ext

import io.github.charlietap.chasm.type.CompositeType
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.FunctionType

internal fun DefinedType.functionType(): FunctionType? {
    return (subType.compositeType as? CompositeType.Function)?.functionType
}
