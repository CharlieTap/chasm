package io.github.charlietap.chasm.runtime.host

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.host.UnsafeHostApi
import kotlinx.cinterop.ByteVar
import kotlinx.cinterop.CPointer
import kotlinx.cinterop.ExperimentalForeignApi

@InternalChasmApi
@OptIn(ExperimentalForeignApi::class)
interface PointerHostMemory : HostMemory {

    @UnsafeHostApi
    fun unsafeBorrowPointer(): CPointer<ByteVar>
}
