package io.github.charlietap.chasm.compiler.backend.analysis.gc

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.table.CompositeKind
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import io.github.charlietap.chasm.type.table.Types

@InternalChasmApi
data class FieldStorage(
    val type: TypeWord,
    val lanes: List<Lane>,
)

@InternalChasmApi
data class StructStorage(
    val className: String,
    val fields: List<FieldStorage>,
    val inlineLanes: Int,
    val final: Boolean,
) {

    val spilledInts: Int = spilledLanes(LaneKind.INT)

    val spilledReferences: Int = spilledLanes(LaneKind.REFERENCE)

    private fun spilledLanes(kind: LaneKind): Int {
        return fields.sumOf { field -> field.lanes.count { lane -> lane.spilled && lane.kind == kind } }
    }
}

@InternalChasmApi
data class ArrayStorage(
    val className: String,
    val elementShift: Int,
)

@InternalChasmApi
class StoragePlans(
    private val moduleTypes: ModuleTypes,
    private val family: StorageFamily,
) {
    private val types = moduleTypes.table
    private val structs = arrayOfNulls<StructStorage>(types.size)
    private val arrays = arrayOfNulls<ArrayStorage>(types.size)
    private val unsupported = arrayOfNulls<String>(types.size)
    private val emptyStructClass = family.roots.first { root -> root.intLanes == 1 && root.referenceLanes == 0 }
    private val ranking = compareBy<Placement> { placement -> placement.unpaddedBytes }
        .thenByDescending { placement -> placement.inlineFields }
        .thenByDescending { placement -> placement.inlineComponents }
        .thenBy { placement -> placement.unusedIntLanes }
        .thenBy { placement -> placement.superclasses }

    init {
        for (id in 0 until types.size) {
            try {
                when (types.compositeKind(id)) {
                    CompositeKind.Struct -> structs[id] = structStorage(id)
                    CompositeKind.Array -> arrays[id] = arrayStorage(id)
                    CompositeKind.Function -> Unit
                }
            } catch (shape: UnsupportedShape) {
                unsupported[id] = shape.message.orEmpty()
            }
        }
    }

    fun struct(typeIndex: Int): StructStorage {
        return structs[supported(typeIndex)] ?: error("type $typeIndex is not a struct type")
    }

    fun array(typeIndex: Int): ArrayStorage {
        return arrays[supported(typeIndex)] ?: error("type $typeIndex is not an array type")
    }

    fun laneOwner(
        storage: StructStorage,
        lane: Lane,
    ): String {
        return family.storageClass(storage.className).declaringClass(lane).name
    }

    private fun supported(typeIndex: Int): Int {

        val id = moduleTypes.id(typeIndex)
        val reason = unsupported[id]
        if (reason != null) {
            throw UnsupportedShape(reason)
        }

        return id
    }

    private fun structStorage(id: Int): StructStorage {

        val fields = List(types.fieldCount(id)) { index -> types.field(id, index) }
        val kinds = fields.map(::laneKinds)
        val superType = types.superType(id)
        val parent = if (superType == Types.NO_SUPER_TYPE) null else structs[superType]

        return if (parent == null && fields.isEmpty()) {
            StructStorage(emptyStructClass.name, emptyList(), inlineLanes(emptyStructClass), emptyStructClass.final)
        } else {
            place(parent, fields, kinds)
        }
    }

    private fun place(
        parent: StructStorage?,
        fields: List<TypeWord>,
        kinds: List<List<LaneKind>>,
    ): StructStorage {

        val inherited = parent?.fields.orEmpty()
        val inheritedLanes = laneCounts(inherited)
        val addedFieldKinds = kinds.subList(inherited.size, kinds.size)
        val parentClass = parent?.let { storage -> family.storageClass(storage.className) }
        val spillingInherited = parentClass?.final == true

        val search = PlacementSearch(inheritedLanes, addedFieldKinds, spillingInherited)
        val roots = parentClass?.let(::listOf) ?: family.roots
        for (root in roots) {
            search.visit(root, superclasses(root))
        }
        val storageClass = checkNotNull(search.best).storageClass

        val cursor = LaneCursor(storageClass, inheritedLanes, spillingInherited)
        val addedLanes = addedFieldKinds.map { fieldKinds -> fieldKinds.map(cursor::lane) }
        val placedFields = fields.mapIndexed { index, field ->
            val lanes = if (index < inherited.size) inherited[index].lanes else addedLanes[index - inherited.size]
            FieldStorage(field, lanes)
        }

        return StructStorage(storageClass.name, placedFields, inlineLanes(storageClass), storageClass.final)
    }

    private fun inlineLanes(storageClass: StorageClass): Int {
        return storageClass.intLanes + storageClass.referenceLanes
    }

    private fun laneCounts(fields: List<FieldStorage>): LaneCounts {

        var inlineInts = 0
        var inlineReferences = 0
        var spilledInts = 0
        var spilledReferences = 0
        for (field in fields) {
            for (lane in field.lanes) {
                when {
                    lane.spilled && lane.kind == LaneKind.INT -> spilledInts++
                    lane.spilled -> spilledReferences++
                    lane.kind == LaneKind.INT -> inlineInts++
                    else -> inlineReferences++
                }
            }
        }

        return LaneCounts(inlineInts, inlineReferences, spilledInts, spilledReferences)
    }

    private fun unpaddedBytes(
        storageClass: StorageClass,
        spilledInts: Int,
        spilledReferences: Int,
    ): Int {

        val spillFields = if (storageClass.final) SPILL_ARRAY_FIELD_BYTES else 0
        val lanes = storageClass.intLanes + storageClass.referenceLanes

        return LANE_BYTES * lanes + spillFields + unpaddedArrayBytes(spilledInts) + unpaddedArrayBytes(spilledReferences)
    }

    private fun unpaddedArrayBytes(length: Int): Int {
        return if (length == 0) 0 else ARRAY_BYTES + LANE_BYTES * length
    }

    private fun superclasses(storageClass: StorageClass): Int {
        return generateSequence(storageClass.superclass) { superclass -> superclass.superclass }.count()
    }

    private fun laneKinds(field: TypeWord): List<LaneKind> {
        return when {
            field.isReference -> ONE_REFERENCE
            field.code == TypeCode.I64 || field.code == TypeCode.F64 -> TWO_INTS
            field.code == TypeCode.V128 -> throw UnsupportedShape("v128 fields cannot be stored in a struct")
            else -> ONE_INT
        }
    }

    fun array(kind: ArrayElementKind): ArrayStorage {
        return when (kind) {
            ArrayElementKind.BYTE -> I8_ARRAY
            ArrayElementKind.CHAR -> I16_ARRAY
            ArrayElementKind.INT -> I32_ARRAY
            ArrayElementKind.LONG -> I64_ARRAY
            ArrayElementKind.FLOAT -> F32_ARRAY
            ArrayElementKind.DOUBLE -> F64_ARRAY
            ArrayElementKind.REFERENCE -> REF_ARRAY
        }
    }

    private fun arrayStorage(id: Int): ArrayStorage {

        val element = types.field(id, 0)
        if (element.storage == TypeWord.V128) {
            throw UnsupportedShape("v128 elements cannot be stored in an array")
        }

        return array(arrayElementKind(element))
    }

    private inner class PlacementSearch(
        private val inherited: LaneCounts,
        private val addedFieldKinds: List<List<LaneKind>>,
        private val spillingInherited: Boolean,
    ) {

        var best: Placement? = null
            private set

        fun visit(
            storageClass: StorageClass,
            superclasses: Int,
        ) {

            val placement = placement(storageClass, superclasses)
            if (placement == null) {
                for (subclass in storageClass.subclasses) {
                    visit(subclass, superclasses + 1)
                }
                return
            }

            val current = best
            if (current == null || ranking.compare(placement, current) < 0) {
                best = placement
            }
        }

        private fun placement(
            storageClass: StorageClass,
            superclasses: Int,
        ): Placement? {

            val cursor = LaneCursor(storageClass, inherited, spillingInherited)
            var inlineFields = 0
            var inlineComponents = 0
            for (fieldKinds in addedFieldKinds) {
                var fieldInline = true
                for (kind in fieldKinds) {
                    if (!storageClass.final && !cursor.fitsInline(kind)) {
                        return null
                    }
                    if (cursor.advance(kind)) {
                        inlineComponents++
                    } else {
                        fieldInline = false
                    }
                }
                if (fieldInline) {
                    inlineFields++
                }
            }

            return Placement(
                storageClass = storageClass,
                unpaddedBytes = unpaddedBytes(storageClass, cursor.spilledInts, cursor.spilledReferences),
                inlineFields = inlineFields,
                inlineComponents = inlineComponents,
                unusedIntLanes = storageClass.intLanes - cursor.inlineInts,
                superclasses = superclasses,
            )
        }
    }

    private class LaneCounts(
        val inlineInts: Int,
        val inlineReferences: Int,
        val spilledInts: Int,
        val spilledReferences: Int,
    )

    private class LaneCursor(
        private val storageClass: StorageClass,
        inherited: LaneCounts,
        private var spilling: Boolean,
    ) {

        var inlineInts = inherited.inlineInts
            private set
        var inlineReferences = inherited.inlineReferences
            private set
        var spilledInts = inherited.spilledInts
            private set
        var spilledReferences = inherited.spilledReferences
            private set

        fun fitsInline(kind: LaneKind): Boolean {
            return if (kind == LaneKind.INT) {
                !spilling && inlineInts < storageClass.intLanes
            } else {
                !spilling && inlineReferences < storageClass.referenceLanes
            }
        }

        fun lane(kind: LaneKind): Lane {

            val inline = fitsInline(kind)

            return Lane(kind, take(kind, inline), spilled = !inline)
        }

        fun advance(kind: LaneKind): Boolean {

            val inline = fitsInline(kind)
            take(kind, inline)

            return inline
        }

        private fun take(
            kind: LaneKind,
            inline: Boolean,
        ): Int {

            if (!inline) {
                spilling = true
            }

            return when {
                inline && kind == LaneKind.INT -> inlineInts++
                inline -> inlineReferences++
                kind == LaneKind.INT -> spilledInts++
                else -> spilledReferences++
            }
        }
    }

    private class Placement(
        val storageClass: StorageClass,
        val unpaddedBytes: Int,
        val inlineFields: Int,
        val inlineComponents: Int,
        val unusedIntLanes: Int,
        val superclasses: Int,
    )

    private companion object {
        const val LANE_BYTES = 4
        const val SPILL_ARRAY_FIELD_BYTES = 8
        const val ARRAY_BYTES = 12

        val ONE_INT = listOf(LaneKind.INT)
        val TWO_INTS = listOf(LaneKind.INT, LaneKind.INT)
        val ONE_REFERENCE = listOf(LaneKind.REFERENCE)

        val I8_ARRAY = ArrayStorage("L${STORAGE_PACKAGE}I8Array;", ArrayElementKind.BYTE.shift)
        val I16_ARRAY = ArrayStorage("L${STORAGE_PACKAGE}I16Array;", ArrayElementKind.CHAR.shift)
        val I32_ARRAY = ArrayStorage("L${STORAGE_PACKAGE}I32Array;", ArrayElementKind.INT.shift)
        val I64_ARRAY = ArrayStorage("L${STORAGE_PACKAGE}I64Array;", ArrayElementKind.LONG.shift)
        val F32_ARRAY = ArrayStorage("L${STORAGE_PACKAGE}F32Array;", ArrayElementKind.FLOAT.shift)
        val F64_ARRAY = ArrayStorage("L${STORAGE_PACKAGE}F64Array;", ArrayElementKind.DOUBLE.shift)
        val REF_ARRAY = ArrayStorage("L${STORAGE_PACKAGE}RefArray;", ArrayElementKind.REFERENCE.shift)
    }
}
