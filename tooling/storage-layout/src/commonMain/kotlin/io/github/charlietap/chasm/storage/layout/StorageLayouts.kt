package io.github.charlietap.chasm.storage.layout

import com.github.michaelbull.result.getOrElse
import io.github.charlietap.chasm.compiled.format.COMPILED_RUNTIME_ABI
import io.github.charlietap.chasm.compiler.backend.abi.SPILLED_INTS_FIELD
import io.github.charlietap.chasm.compiler.backend.abi.SPILLED_REFERENCES_FIELD
import io.github.charlietap.chasm.compiler.backend.abi.binaryName
import io.github.charlietap.chasm.compiler.backend.analysis.gc.FieldStorage
import io.github.charlietap.chasm.compiler.backend.analysis.gc.Lane
import io.github.charlietap.chasm.compiler.backend.analysis.gc.LaneKind
import io.github.charlietap.chasm.compiler.backend.analysis.gc.STORAGE_FAMILY
import io.github.charlietap.chasm.compiler.backend.analysis.gc.StoragePlans
import io.github.charlietap.chasm.compiler.backend.analysis.gc.TypeNames
import io.github.charlietap.chasm.compiler.backend.analysis.gc.UnsupportedShape
import io.github.charlietap.chasm.config.ModuleConfig
import io.github.charlietap.chasm.decoder.WasmModuleDecoder
import io.github.charlietap.chasm.embedding.error.ModuleError
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.FieldType
import io.github.charlietap.chasm.type.PackedType
import io.github.charlietap.chasm.type.StorageType
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.PublicTypeCanonicalizer
import io.github.charlietap.chasm.type.table.PublicTypes
import io.github.charlietap.chasm.type.table.TypeCanonicalizer
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.validator.WasmModuleValidator

fun storageLayouts(module: ByteArray): ChasmResult<StorageLayouts, ModuleError> {

    val config = ModuleConfig()
    val decoded = WasmModuleDecoder(config, module).getOrElse { error ->
        return ChasmResult.Error(ModuleError.Malformed(error.toString()))
    }
    val validated = WasmModuleValidator(config, decoded).getOrElse { error ->
        return ChasmResult.Error(ModuleError.Invalid(error.toString()))
    }

    return ChasmResult.Success(storageLayouts(validated.types))
}

fun storageLayouts(types: List<DefinedType>): StorageLayouts {

    val canonicalizer = TypeCanonicalizer()
    val publicTypeCanonicalizer = PublicTypeCanonicalizer(canonicalizer)
    val ids = IntArray(types.size) { typeIndex -> publicTypeCanonicalizer.id(types[typeIndex]) }

    return storageLayouts(ModuleTypes(canonicalizer.types, ids, invalid = null))
}

private fun storageLayouts(types: ModuleTypes): StorageLayouts {
    return StorageLayouts(types, StoragePlans(types, STORAGE_FAMILY), TypeNames(types.table), PublicTypes(types.table))
}

class StorageLayouts internal constructor(
    private val moduleTypes: ModuleTypes,
    private val plans: StoragePlans,
    private val names: TypeNames,
    private val publicTypes: PublicTypes,
) {
    val runtimeAbi: Int = COMPILED_RUNTIME_ABI

    private val types = moduleTypes.table

    fun struct(typeIndex: Int): StructLayout? {

        if (!isKind(typeIndex, CompositeKind.Struct)) {
            return null
        }

        val storage = try {
            plans.struct(typeIndex)
        } catch (_: UnsupportedShape) {
            return null
        }

        return StructLayout(
            typeIndex = typeIndex,
            check = typeCheck(moduleTypes.id(typeIndex)),
            storageClass = binaryName(storage.className),
            fields = storage.fields.map(::fieldLayout),
        )
    }

    fun array(typeIndex: Int): ArrayLayout? {

        if (!isKind(typeIndex, CompositeKind.Array)) {
            return null
        }

        val storage = try {
            plans.array(typeIndex)
        } catch (_: UnsupportedShape) {
            return null
        }

        return ArrayLayout(typeIndex, typeCheck(moduleTypes.id(typeIndex)), binaryName(storage.className))
    }

    private fun isKind(
        typeIndex: Int,
        kind: CompositeKind,
    ): Boolean {
        return typeIndex in 0 until moduleTypes.count && types.compositeKind(moduleTypes.id(typeIndex)) == kind
    }

    private fun typeCheck(id: Int): TypeCheck {
        return TypeCheck(
            rttKey = names.key(id),
            supertypes = types.depth(id),
            final = types.isFinal(id),
        )
    }

    private fun fieldLayout(field: FieldStorage): FieldLayout {

        val type = publicTypes.fieldType(field.type)
        val lanes = field.lanes
        val slots = when {
            lanes.size == 2 -> WideNumberSlots(slot(lanes[0]), slot(lanes[1]))
            lanes[0].kind == LaneKind.INT -> NumberSlot(slot(lanes[0]), packedType(type))
            else -> ReferenceSlot(slot(lanes[0]), referenceCheck(field.type))
        }

        return FieldLayout(type, slots)
    }

    private fun packedType(type: FieldType): PackedType? {
        return (type.storageType as? StorageType.Packed)?.type
    }

    private fun referenceCheck(type: TypeWord): TypeCheck? {
        return if (type.isConcrete && types.compositeKind(type.id) != CompositeKind.Function) typeCheck(type.id) else null
    }

    private fun slot(lane: Lane): Slot {
        return when {
            !lane.spilled -> InlineSlot(lane.fieldName())
            lane.kind == LaneKind.INT -> SpilledSlot(SPILLED_INTS_FIELD, lane.index)
            else -> SpilledSlot(SPILLED_REFERENCES_FIELD, lane.index)
        }
    }
}
