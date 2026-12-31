package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.reference.I31Reference
import io.github.charlietap.chasm.runtime.store.Store
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.chasm.type.table.CanonicalResultType
import io.github.charlietap.chasm.type.table.RTT
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord

internal interface ReferenceChecks {

    fun check(type: TypeWord): ReferenceCheck

    fun parameters(function: RTT): Array<ReferenceCheck?>

    fun results(function: RTT): Array<ReferenceCheck?>

    fun owned(value: Any): Boolean

    fun includes(
        check: ReferenceCheck,
        other: ReferenceCheck,
    ): Boolean

    fun includesHeap(
        check: ReferenceCheck,
        other: ReferenceCheck,
    ): Boolean
}

@InternalChasmApi
sealed interface ReferenceCheck {

    val type: TypeWord

    val admitsUncheckedWrites: Boolean

    fun accepts(value: Any?): Boolean
}

internal class StoreReferenceChecks(
    private val managedStore: ManagedStore,
    private val functions: ManagedFunctions,
    private val store: Store,
) : ReferenceChecks {

    override fun check(type: TypeWord): ReferenceCheck {

        val reference = type.storage

        return if (reference.isConcrete) {
            ConcreteReferenceCheck(reference, managedStore.rtts[RTT(reference.id)], managedStore.rtts, functions)
        } else {
            AbstractReferenceCheck(reference, this)
        }
    }

    override fun parameters(function: RTT): Array<ReferenceCheck?> {
        return checks(functionType(function).parameters)
    }

    override fun results(function: RTT): Array<ReferenceCheck?> {
        return checks(functionType(function).results)
    }

    override fun owned(value: Any): Boolean {
        return when (value) {
            is ManagedFunction -> functions.owns(value)
            is ManagedStruct, is ManagedArray -> managedStore.types.type(value) >= 0
            is WasmException -> value.store === store
            else -> true
        }
    }

    override fun includes(
        check: ReferenceCheck,
        other: ReferenceCheck,
    ): Boolean {
        return matches(other.type, check.type)
    }

    override fun includesHeap(
        check: ReferenceCheck,
        other: ReferenceCheck,
    ): Boolean {
        return matches(other.type.nonNull(), check.type.nonNull())
    }

    private fun matches(
        sub: TypeWord,
        sup: TypeWord,
    ): Boolean {
        return managedStore.withTypes { types -> types.matches(sub, sup) }
    }

    private fun functionType(function: RTT): CanonicalFunctionType {
        return managedStore.withTypes { types -> types.table.functionType(function.value) }
    }

    private fun checks(types: CanonicalResultType): Array<ReferenceCheck?> {
        return Array(types.size) { index -> if (types[index].isReference) check(types[index]) else null }
    }
}

private class AbstractReferenceCheck(
    override val type: TypeWord,
    private val checks: ReferenceChecks,
) : ReferenceCheck {

    override val admitsUncheckedWrites: Boolean = type.isNullable && (type.code == TypeCode.ANY || type.code == TypeCode.EXTERN)

    override fun accepts(value: Any?): Boolean {

        if (value == null) {
            return type.isNullable
        }

        if (!checks.owned(value)) {
            return false
        }

        return when (type.code) {
            TypeCode.FUNC -> value is ManagedFunction
            TypeCode.EXTERN, TypeCode.ANY -> value !is ManagedFunction && value !is WasmException
            TypeCode.EQ -> value is ManagedStruct || value is ManagedArray || value is I31Reference
            TypeCode.STRUCT -> value is ManagedStruct
            TypeCode.ARRAY -> value is ManagedArray
            TypeCode.I31 -> value is I31Reference
            TypeCode.EXN -> value is WasmException
            else -> false
        }
    }
}

private class ConcreteReferenceCheck(
    override val type: TypeWord,
    private val expected: Rtt,
    private val rtts: RttTable,
    private val functions: ManagedFunctions,
) : ReferenceCheck {

    override val admitsUncheckedWrites: Boolean = false

    override fun accepts(value: Any?): Boolean {
        return when (value) {
            null -> type.isNullable
            is CompiledStruct -> value.rtt.isSubTypeOf(expected)
            is CompiledArray -> value.rtt.isSubTypeOf(expected)
            is ManagedFunction -> functions.owns(value) && rtts[RTT(value.rtt)].isSubTypeOf(expected)
            else -> false
        }
    }
}
