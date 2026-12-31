package io.github.charlietap.chasm.compiled.internal

import io.github.charlietap.chasm.compiled.CompiledModule
import io.github.charlietap.chasm.runtime.compiled.gc.CompiledStruct
import io.github.charlietap.chasm.runtime.compiled.gc.StorageField
import io.github.charlietap.chasm.runtime.compiled.gc.StorageLane
import io.github.charlietap.chasm.runtime.compiled.gc.StructAllocator
import io.github.charlietap.chasm.runtime.compiled.gc.StructStorageLayout
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord

internal class CompiledStructLayouts(
    private val lanes: LongArray,
    private val structs: CompiledModule,
) {

    private val lanesByType: Map<Int, StructLanes> = decode()

    fun layout(
        typeIndex: Int,
        fields: List<TypeWord>,
    ): StructStorageLayout? {

        val structLanes = lanesByType[typeIndex] ?: return null
        var nextLane = 0
        val storageFields = fields.map { field ->
            val width = if (isWide(field)) 2 else 1
            val fieldLanes = List(width) { offset -> structLanes.lanes[nextLane + offset] }
            nextLane += width
            StorageField(field, fieldLanes)
        }

        return StructStorageLayout(storageFields, structLanes.bytes, StructAllocator { rtt -> structs.newStruct(typeIndex, rtt) as CompiledStruct })
    }

    private fun decode(): Map<Int, StructLanes> {

        val decoded = HashMap<Int, StructLanes>()
        var position = 0

        while (position < lanes.size) {
            val type = lanes[position].toInt()
            val bytes = lanes[position + 1].toInt()
            val count = lanes[position + 2].toInt()
            val firstLane = position + LANES_OFFSET
            decoded[type] = StructLanes(bytes, List(count) { lane -> storageLane(lanes[firstLane + lane]) })
            position = firstLane + count
        }

        return decoded
    }

    private fun storageLane(encoded: Long): StorageLane {
        return StorageLane((encoded ushr 1).toInt(), encoded and SPILLED != 0L)
    }

    private fun isWide(type: TypeWord): Boolean {

        val bits = type.storage.bits

        return bits == TypeCode.I64 || bits == TypeCode.F64
    }

    private class StructLanes(
        val bytes: Int,
        val lanes: List<StorageLane>,
    )

    private companion object {
        const val LANES_OFFSET = 3
        const val SPILLED = 1L
    }
}
