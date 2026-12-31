package io.github.charlietap.chasm.validator.type

import io.github.charlietap.chasm.type.table.CanonicalResultType

internal class InstructionType(
    val inputs: CanonicalResultType,
    val outputs: CanonicalResultType,
)
