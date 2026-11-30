package io.github.charlietap.chasm.runtime.execution

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
const val ARRAY_OVERHEAD = 32

@InternalChasmApi
fun maximumArrayLength(
    shift: Int,
    gcHeapLimit: Long?,
): Int {

    val largestArrayBytes = minOf(gcHeapLimit ?: Long.MAX_VALUE, Int.MAX_VALUE.toLong())

    return ((largestArrayBytes - ARRAY_OVERHEAD) shr shift).toInt()
}
