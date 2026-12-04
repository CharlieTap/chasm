package io.github.charlietap.chasm.executor.instantiator.allocation.data

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.declarations.ModuleDeclarations

@InternalChasmApi
class DataPayloads(
    val payloads: Array<ByteArray?>,
) {

    fun close() {
        payloads.fill(null)
    }
}

internal typealias DataPayloadPreparer = (ModuleDeclarations) -> DataPayloads

internal fun DataPayloadPreparer(
    module: ModuleDeclarations,
): DataPayloads {
    val segments = module.dataSegments
    return DataPayloads(Array(segments.size) { index -> segments[index].bytes })
}
