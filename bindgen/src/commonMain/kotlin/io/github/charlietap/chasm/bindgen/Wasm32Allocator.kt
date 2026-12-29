package io.github.charlietap.chasm.bindgen

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
public class Wasm32Allocator(
    module: ModuleInstance,
    allocFunction: String,
    freeFunction: String,
) {

    private val allocation = module.function(allocFunction)

    private val deallocation = module.function(freeFunction)

    public fun alloc(size: Int): Int {

        allocation.writeI32(0, size)
        allocation.invoke()

        return allocation.readI32(0)
    }

    public fun free(address: Int) {
        deallocation.writeI32(0, address)
        deallocation.invoke()
    }

    public inline fun <T> withAllocation(
        size: Int,
        block: (address: Int) -> T,
    ): T {

        val address = alloc(size)
        val result = try {
            block(address)
        } catch (failure: Throwable) {
            runCatching { free(address) }.onFailure(failure::addSuppressed)
            throw failure
        }
        free(address)

        return result
    }
}
