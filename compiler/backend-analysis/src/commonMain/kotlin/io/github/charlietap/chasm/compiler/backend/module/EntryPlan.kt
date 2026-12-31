package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiler.backend.abi.EntryShape
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummary
import io.github.charlietap.chasm.compiler.backend.function.SignatureId
import io.github.charlietap.chasm.type.ext.functionType
import io.github.charlietap.chasm.type.table.ModuleTypes
import io.github.charlietap.chasm.type.table.Types

@InternalChasmApi
enum class EntryGrouping {
    Shape,
    CalledTypes,
}

@InternalChasmApi
class EntryLimits(
    val grouping: EntryGrouping,
    val calledTypeGroup: Int,
    val residualGroup: Int,
    val referencedOnly: Boolean,
)

@InternalChasmApi
class EntryGroup(
    val number: Int,
    val shape: EntryShape,
    val signature: SignatureId,
    val members: IntArray,
)

@InternalChasmApi
class EntryPlan internal constructor(
    val groups: List<EntryGroup>,
    private val groupOf: IntArray,
    private val idOf: IntArray,
) {

    val tasks: List<List<EntryGroup>> = groups.chunked(GROUPS_PER_TASK)

    fun group(function: FunctionIndex): EntryGroup {
        return groups[groupOf[function.index]]
    }

    fun id(function: FunctionIndex): Int {
        return idOf[function.index]
    }

    private companion object {
        const val GROUPS_PER_TASK = 32
    }
}

@InternalChasmApi
class EntryPlanner(
    private val limits: EntryLimits,
    private val reference: String,
) {

    fun plan(
        types: TypePlan,
        code: CirModule,
        summaries: List<FunctionSummary>,
        signatures: SignaturePlan,
    ): EntryPlan {

        val spaces = types.spaces
        val buckets = LinkedHashMap<EntryBucket, MutableList<Int>>()
        val named = namedTypes(summaries, spaces.types)
        val referenced = referencedFunctions(spaces.declaredReferences, summaries)
        val shapes = arrayOfNulls<EntryShape>(spaces.typeCount)

        for (function in code.functions) {
            val type = function.type.index
            val shape = shapes[type] ?: EntryShape(spaces.functionType(function.type), reference).also { created -> shapes[type] = created }
            val bucket = bucket(function.index.index, type, shape, spaces.types, named, referenced)
            buckets.getOrPut(bucket, ::ArrayList) += function.index.index
        }

        val groups = ArrayList<EntryGroup>()
        val groupOf = IntArray(spaces.functionCount) { NO_GROUP }
        val idOf = IntArray(spaces.functionCount) { NO_GROUP }
        for ((bucket, members) in buckets) {
            val limit = when (bucket) {
                is EntryBucket.Residual -> limits.residualGroup
                is EntryBucket.NamedType,
                is EntryBucket.NamedAncestor,
                -> limits.calledTypeGroup
            }
            for (chunk in members.chunked(limit)) {
                val number = groups.size
                val signature = signatures.id(spaces.functionTypeIndex(FunctionIndex(chunk.first())))
                chunk.forEachIndexed { id, function ->
                    groupOf[function] = number
                    idOf[function] = id
                }
                groups += EntryGroup(number, bucket.shape, signature, chunk.toIntArray())
            }
        }

        return EntryPlan(groups, groupOf, idOf)
    }

    private fun bucket(
        function: Int,
        type: Int,
        shape: EntryShape,
        types: ModuleTypes,
        named: BooleanArray,
        referenced: BooleanArray,
    ): EntryBucket {

        if (limits.grouping == EntryGrouping.Shape || (limits.referencedOnly && !referenced[function])) {
            return EntryBucket.Residual(shape)
        }

        val id = types.id(type)
        if (named[id]) {
            return EntryBucket.NamedType(shape, id)
        }

        val ancestor = nearestAncestor(id, types.table, named)
        if (ancestor != null) {
            return EntryBucket.NamedAncestor(shape, ancestor)
        }

        return EntryBucket.Residual(shape)
    }

    private fun namedTypes(
        summaries: List<FunctionSummary>,
        types: ModuleTypes,
    ): BooleanArray {

        val named = BooleanArray(types.table.size)
        for (summary in summaries) {
            for (type in summary.indirectTypes) {
                named[types.id(type)] = true
            }
        }

        return named
    }

    private fun nearestAncestor(
        id: Int,
        types: Types,
        named: BooleanArray,
    ): Int? {

        var ancestor = types.superType(id)
        while (ancestor != Types.NO_SUPER_TYPE && !named[ancestor]) {
            ancestor = types.superType(ancestor)
        }

        return ancestor.takeUnless { id -> id == Types.NO_SUPER_TYPE }
    }

    private fun referencedFunctions(
        declared: BooleanArray,
        summaries: List<FunctionSummary>,
    ): BooleanArray {

        val referenced = declared.copyOf()
        for (summary in summaries) {
            for (function in summary.referenced) {
                referenced[function] = true
            }
        }

        return referenced
    }

    private sealed interface EntryBucket {

        val shape: EntryShape

        data class NamedType(
            override val shape: EntryShape,
            val id: Int,
        ) : EntryBucket

        data class NamedAncestor(
            override val shape: EntryShape,
            val id: Int,
        ) : EntryBucket

        data class Residual(override val shape: EntryShape) : EntryBucket
    }

    private companion object {
        const val NO_GROUP = -1
    }
}
