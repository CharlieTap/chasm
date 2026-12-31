package io.github.charlietap.chasm.runtime.compiled.gc

import io.github.charlietap.chasm.host.HostGcType
import io.github.charlietap.chasm.type.table.RTT
import io.github.charlietap.chasm.type.table.TypeWord

internal class RttShapeLayouts(
    private val managedStore: ManagedStore,
) : ShapeLayouts {

    override fun struct(value: Any): StructLayout? {

        if (value !is CompiledStruct || managedStore.types.type(value) < 0) {
            return null
        }

        return structLayout(value.rtt)
    }

    override fun structStorage(value: Any): StructStorageLayout? {

        if (value !is CompiledStruct || managedStore.types.type(value) < 0) {
            return null
        }

        return value.rtt.layout as? StructStorageLayout
    }

    override fun array(value: Any): ArrayLayout? {

        if (value !is CompiledArray || managedStore.types.type(value) < 0) {
            return null
        }

        return arrayLayout(value.rtt)
    }

    override fun struct(type: HostGcType): StructLayout {
        return structLayout(managedStore.rtts[RTT(type.id)])
    }

    override fun array(type: HostGcType): ArrayLayout {
        return arrayLayout(managedStore.rtts[RTT(type.id)])
    }

    private fun structLayout(rtt: Rtt): StructLayout {

        rtt.structLayout?.let { layout -> return layout }

        val storage = rtt.layout
        require(storage is StructStorageLayout) { "type ${rtt.id} is not a struct type" }

        val fields = storage.fields
        val layout = StructLayout(
            type = HostGcType(rtt.id),
            rtt = rtt,
            storageLayout = storage,
            mutable = BooleanArray(fields.size) { index -> fields[index].type.isMutable },
            checks = Array(fields.size) { index -> referenceCheck(fields[index].type) },
        )
        rtt.structLayout = layout

        return layout
    }

    private fun arrayLayout(rtt: Rtt): ArrayLayout {

        rtt.arrayLayout?.let { layout -> return layout }

        val storage = rtt.layout
        require(storage is ArrayStorageLayout) { "type ${rtt.id} is not an array type" }

        val layout = ArrayLayout(
            type = HostGcType(rtt.id),
            rtt = rtt,
            storageLayout = storage,
            mutable = storage.type.isMutable,
            check = referenceCheck(storage.type),
        )
        rtt.arrayLayout = layout

        return layout
    }

    private fun referenceCheck(type: TypeWord): ReferenceCheck? {
        return if (type.isReference) managedStore.checks.check(type) else null
    }
}
