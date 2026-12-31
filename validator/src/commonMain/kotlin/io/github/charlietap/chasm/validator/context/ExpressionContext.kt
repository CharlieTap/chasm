package io.github.charlietap.chasm.validator.context

import io.github.charlietap.chasm.validator.type.CanonicalResultType

internal interface ExpressionContext {
    var expressionResultType: CanonicalResultType?
}

internal class ExpressionContextImpl(
    override var expressionResultType: CanonicalResultType? = null,
) : ExpressionContext
