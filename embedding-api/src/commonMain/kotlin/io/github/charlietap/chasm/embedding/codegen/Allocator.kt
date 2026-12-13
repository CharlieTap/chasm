package io.github.charlietap.chasm.embedding.codegen

import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.expect

interface Allocator<T> {

    fun alloc(size: T): T

    fun free(address: T)
}

class Wasm32Allocator(
    instance: Instance,
    allocFunction: String,
    freeFunction: String,
) : Allocator<Int> {

    private val allocation = function(instance, allocFunction).unboxed()

    private val deallocation = function(instance, freeFunction).unboxed()

    override fun alloc(size: Int): Int {

        allocation.writeI32(0, size)
        allocation().expect("Failed to allocate $size bytes")

        return allocation.readI32(0)
    }

    override fun free(address: Int) {
        deallocation.writeI32(0, address)
        deallocation().expect("Failed to free address $address")
    }
}
