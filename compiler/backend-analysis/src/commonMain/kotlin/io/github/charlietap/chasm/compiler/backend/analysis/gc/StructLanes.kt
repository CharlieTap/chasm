package io.github.charlietap.chasm.compiler.backend.analysis.gc

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.ModuleTypes

@InternalChasmApi
class StructLanes(
    private val plans: StoragePlans,
    private val moduleTypes: ModuleTypes,
    private val sizes: StructSizes,
) {

    val structs: Map<Int, StructStorage> = (0 until moduleTypes.count)
        .filter { index -> moduleTypes.table.compositeKind(moduleTypes.id(index)) == CompositeKind.Struct }
        .mapNotNull { index -> supported(index)?.let { storage -> index to storage } }
        .toMap()

    fun encode(): LongArray {

        val values = ArrayList<Long>()
        structs.forEach { (type, storage) ->
            val lanes = storage.fields.flatMap { field -> field.lanes }
            values += type.toLong()
            values += sizes.bytes(storage).toLong()
            values += lanes.size.toLong()
            lanes.forEach { lane ->
                values += (lane.index.toLong() shl 1) or if (lane.spilled) SPILLED else 0L
            }
        }

        return values.toLongArray()
    }

    private fun supported(index: Int): StructStorage? {
        return try {
            plans.struct(index)
        } catch (_: UnsupportedShape) {
            null
        }
    }

    private companion object {
        const val SPILLED = 1L
    }
}
