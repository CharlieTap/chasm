package io.github.charlietap.chasm.embedding.internal

import io.github.charlietap.chasm.reference.ArrayReference
import io.github.charlietap.chasm.reference.ExceptionReference
import io.github.charlietap.chasm.reference.FunctionReference
import io.github.charlietap.chasm.reference.I31Reference
import io.github.charlietap.chasm.reference.StructReference
import io.github.charlietap.chasm.runtime.encoder.RV_NULL
import io.github.charlietap.chasm.runtime.encoder.RV_SHIFT_BITS
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_ARRAY
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_EXCEPTION
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_EXTERN
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_FUNCTION
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_HOST
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_I31
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_MASK
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_NULL
import io.github.charlietap.chasm.runtime.encoder.RV_TYPE_STRUCT
import io.github.charlietap.chasm.runtime.heap.WasmHeap
import io.github.charlietap.chasm.runtime.type.ReferenceTypeTest
import io.github.charlietap.chasm.type.ReferenceType
import io.github.charlietap.chasm.type.table.RTT
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord

internal interface ReferenceCodec {

    fun decode(raw: Long): Any?

    fun encode(
        type: TypeWord,
        value: Any?,
    ): Long

    fun matches(
        type: TypeWord,
        raw: Long,
    ): Boolean

    fun struct(reference: StructReference): HeldStruct

    fun array(reference: ArrayReference): HeldArray

    fun exception(reference: ExceptionReference): HeldException

    fun function(reference: FunctionReference): Int
}

internal class InterpreterReferenceCodec(
    private val binding: EngineBinding,
    private val store: StoreRuntime,
    private val heldReferences: HeldReferences,
    private val heap: WasmHeap,
) : ReferenceCodec {

    override fun decode(raw: Long): Any? {
        return when (raw and RV_TYPE_MASK) {
            RV_TYPE_NULL -> null
            RV_TYPE_I31 -> I31Reference((raw shr RV_SHIFT_BITS).toInt())
            RV_TYPE_STRUCT -> heldReferences.struct(raw, heap.structRuntimeTypeIdOrNegative(raw))
            RV_TYPE_ARRAY -> heldReferences.array(raw, heap.arrayRuntimeTypeIdOrNegative(raw))
            RV_TYPE_EXCEPTION -> heldReferences.exception(raw)
            RV_TYPE_FUNCTION -> InterpreterFunctionReference(binding, (raw shr RV_SHIFT_BITS).toInt())
            RV_TYPE_HOST -> heap.hostValue(raw)
            RV_TYPE_EXTERN -> decode(raw shr RV_SHIFT_BITS)
            else -> error("not a reference word: $raw")
        }
    }

    override fun encode(
        type: TypeWord,
        value: Any?,
    ): Long {

        if (value == null) {
            require(type.isNullable) { "null is not a value of ${described(type)}" }
            return RV_NULL
        }

        val isAbstract = !type.isConcrete
        if (isAbstract && type.code == TypeCode.EXTERN) {
            return externalized(value)
        }

        if (isAbstract && type.code == TypeCode.ANY && hostObject(value)) {
            return scopedExtern(value) shr RV_SHIFT_BITS
        }

        val raw = internal(value)
        require(matches(type, raw)) { "$value is not a value of ${described(type)}" }

        return raw
    }

    override fun matches(
        type: TypeWord,
        raw: Long,
    ): Boolean {

        val tag = raw and RV_TYPE_MASK
        if (tag == RV_TYPE_NULL) {
            return type.isNullable
        }

        if (!type.isConcrete) {
            return ReferenceTypeTest.from(type).acceptedReferenceTags and (1 shl tag.toInt()) != 0
        }

        val actual = when (tag) {
            RV_TYPE_STRUCT -> heap.structRuntimeTypeIdOrNegative(raw)
            RV_TYPE_ARRAY -> heap.arrayRuntimeTypeIdOrNegative(raw)
            RV_TYPE_FUNCTION -> functionRuntimeType(raw)
            else -> NO_RUNTIME_TYPE
        }

        return actual != NO_RUNTIME_TYPE && store.store.types.isSubType(RTT(actual), RTT(type.id))
    }

    override fun struct(reference: StructReference): HeldStruct {

        require(reference is HeldStruct) { "not a struct of this store" }
        requireOwned(reference.engine() === binding.engine)

        return reference
    }

    override fun array(reference: ArrayReference): HeldArray {

        require(reference is HeldArray) { "not an array of this store" }
        requireOwned(reference.engine() === binding.engine)

        return reference
    }

    override fun exception(reference: ExceptionReference): HeldException {

        require(reference is HeldException) { "not an exception of this store" }
        requireOwned(reference.engine() === binding.engine)

        return reference
    }

    override fun function(reference: FunctionReference): Int {

        require(reference is InterpreterFunctionReference) { "not a function of this store" }
        requireOwned(reference.engine() === binding.engine)

        return reference.address
    }

    private fun externalized(value: Any): Long {

        if (internalizable(value)) {
            return (internal(value) shl RV_SHIFT_BITS) or RV_TYPE_EXTERN
        }

        return scopedExtern(value)
    }

    private fun internalizable(value: Any): Boolean {
        return value is I31Reference ||
            value is HeldStruct && value.engine() === binding.engine ||
            value is HeldArray && value.engine() === binding.engine
    }

    private fun scopedExtern(value: Any): Long {
        return heap.createScopedExtern(store.store, value)
    }

    private fun hostObject(value: Any): Boolean {
        return value !is I31Reference &&
            value !is StructReference &&
            value !is ArrayReference &&
            value !is ExceptionReference &&
            value !is FunctionReference
    }

    private fun internal(value: Any): Long {
        return when (value) {
            is I31Reference -> (value.value.toLong() shl RV_SHIFT_BITS) or RV_TYPE_I31
            is HeldStruct -> rooted(struct(value).raw)
            is HeldArray -> rooted(array(value).raw)
            is HeldException -> rooted(exception(value).raw)
            is InterpreterFunctionReference -> (function(value).toLong() shl RV_SHIFT_BITS) or RV_TYPE_FUNCTION
            else -> throw IllegalArgumentException("$value is not a reference of this store")
        }
    }

    private fun functionRuntimeType(raw: Long): Int {

        val function = store.store.functions.getOrNull((raw shr RV_SHIFT_BITS).toInt()) ?: return NO_RUNTIME_TYPE

        return function.rtt.value
    }

    private fun described(type: TypeWord): ReferenceType {
        return store.store.types.publicTypes.referenceType(type)
    }

    private fun rooted(raw: Long): Long {
        return heap.rootScoped(raw)
    }

    private fun requireOwned(owned: Boolean) {
        require(owned) { "the reference belongs to a different store" }
    }

    private companion object {
        const val NO_RUNTIME_TYPE = -1
    }
}
