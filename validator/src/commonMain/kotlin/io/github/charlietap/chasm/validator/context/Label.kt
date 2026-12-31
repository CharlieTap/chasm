package io.github.charlietap.chasm.validator.context

import io.github.charlietap.chasm.validator.type.CanonicalResultType

internal enum class LabelKind {
    Function,
    Block,
    Loop,
    IfThen,
    IfElse,
    TryTable,
}

internal data class Label(
    var kind: LabelKind,
    val inputs: CanonicalResultType,
    val outputs: CanonicalResultType,
    val operandsDepth: Int,
    val localChangesDepth: Int,
    var unreachable: Boolean,
) {
    companion object {
        internal val DEFAULT = Label(
            kind = LabelKind.Function,
            inputs = CanonicalResultType.Empty,
            outputs = CanonicalResultType.Empty,
            operandsDepth = 0,
            localChangesDepth = 0,
            unreachable = false,
        )
    }
}
