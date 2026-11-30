package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.reference.I31Reference
import io.github.charlietap.chasm.runtime.compiled.gc.storage.RefArray
import io.github.charlietap.chasm.runtime.execution.I31_BYTES
import io.github.charlietap.chasm.runtime.execution.arrayBytes
import io.github.charlietap.chasm.runtime.execution.exceptionBytes
import java.util.Collections
import java.util.IdentityHashMap

internal interface ReferenceVisitor {

    fun visit(reference: Any?)
}

internal interface GuestObjectOwner {

    fun owns(reference: Any): Boolean
}

internal class LiveHeapWalk(
    private val owner: GuestObjectOwner,
) : ReferenceVisitor {

    private val visited: MutableSet<Any> = Collections.newSetFromMap(IdentityHashMap())
    private val unscanned = ArrayList<Any>()
    private var bytes = 0L

    override fun visit(reference: Any?) {
        if (reference != null && owner.owns(reference) && visited.add(reference)) {
            unscanned.add(reference)
        }
    }

    fun liveBytes(): Long {

        while (unscanned.isNotEmpty()) {
            scan(unscanned.removeAt(unscanned.lastIndex))
        }

        return bytes
    }

    private fun scan(reference: Any) {
        when (reference) {
            is CompiledStruct -> {
                scanStruct(reference)
            }
            is CompiledArray -> {
                scanArray(reference)
            }
            is WasmException -> {
                scanException(reference)
            }
            is I31Reference -> {
                bytes += I31_BYTES
            }
        }
    }

    private fun scanStruct(struct: CompiledStruct) {

        val layout = struct.rtt.layout as StructStorageLayout
        bytes += layout.bytes

        for (field in layout.referenceFields) {
            visit(layout.readReference(struct, field))
        }
    }

    private fun scanArray(array: CompiledArray) {

        val layout = array.rtt.layout as ArrayStorageLayout
        bytes += arrayBytes(array.length(), layout.element.shift)

        if (array is RefArray) {
            for (element in array.data) {
                visit(element)
            }
        }
    }

    private fun scanException(exception: WasmException) {

        bytes += exceptionBytes(exception.words.size, exception.references.size)

        for (reference in exception.references) {
            visit(reference)
        }
    }
}
