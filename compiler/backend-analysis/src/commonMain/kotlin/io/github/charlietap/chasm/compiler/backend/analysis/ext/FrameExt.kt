package io.github.charlietap.chasm.compiler.backend.analysis.ext

import io.github.charlietap.chasm.cir.Frame
import io.github.charlietap.chasm.runtime.encoder.RV_NULL

internal fun Frame.localInitialValue(index: Int): Long {
    val type = locals[index]
    return if (index < initialisedLocalCount && type.isReference) RV_NULL else 0L
}
