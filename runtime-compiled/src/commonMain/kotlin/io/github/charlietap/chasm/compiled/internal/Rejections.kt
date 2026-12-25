package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModuleError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult

internal fun unreadable(reason: String): ChasmResult.Error<CompiledModuleError.Unreadable> {
    return ChasmResult.Error(CompiledModuleError.Unreadable(rejectionMessage(reason)))
}

internal fun malformed(reason: String): ChasmResult.Error<CompiledModuleError.Malformed> {
    return ChasmResult.Error(CompiledModuleError.Malformed(rejectionMessage(reason)))
}

internal fun incompatible(reason: String): ChasmResult.Error<CompiledModuleError.Incompatible> {
    return ChasmResult.Error(CompiledModuleError.Incompatible(rejectionMessage(reason)))
}

private fun rejectionMessage(reason: String): String {
    return "Compiled module rejected: $reason"
}
