package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirModule
import io.github.charlietap.chasm.cir.FunctionIndex
import io.github.charlietap.chasm.compiler.backend.abi.EntryShape
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummary
import io.github.charlietap.chasm.compiler.backend.analysis.gc.CanonicalFunctionTypes
import io.github.charlietap.chasm.compiler.backend.analysis.gc.resolveDefinedType
import io.github.charlietap.chasm.compiler.backend.analysis.gc.subType
import io.github.charlietap.chasm.compiler.backend.function.SignatureId
import io.github.charlietap.chasm.type.DefinedType
import io.github.charlietap.chasm.type.ext.functionType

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
        val keys = FunctionTypeKeys(spaces.definedTypes, CanonicalFunctionTypes(types.rttKeys))
        val named = namedKeys(summaries, keys)
        val referenced = referencedFunctions(spaces.declaredReferences, summaries)
        val shapes = arrayOfNulls<EntryShape>(spaces.typeCount)

        for (function in code.functions) {
            val type = function.type.index
            val shape = shapes[type] ?: EntryShape(spaces.functionType(function.type), reference).also { created -> shapes[type] = created }
            val bucket = bucket(function.index.index, type, shape, keys, named, referenced)
            buckets.getOrPut(bucket, ::ArrayList) += function.index.index
        }

        val groups = ArrayList<EntryGroup>()
        val groupOf = IntArray(spaces.functionCount) { NO_GROUP }
        val idOf = IntArray(spaces.functionCount) { NO_GROUP }
        for ((bucket, members) in buckets) {
            val limit = if (bucket.kind == BucketKind.Residual) limits.residualGroup else limits.calledTypeGroup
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
        keys: FunctionTypeKeys,
        named: Set<String>,
        referenced: BooleanArray,
    ): EntryBucket {

        if (limits.grouping == EntryGrouping.Shape || (limits.referencedOnly && !referenced[function])) {
            return EntryBucket(shape, BucketKind.Residual, RESIDUAL_KEY)
        }

        val key = keys.key(type)
        if (key in named) {
            return EntryBucket(shape, BucketKind.NamedType, key)
        }

        val ancestor = keys.nearestAncestor(type, named)
        if (ancestor != null) {
            return EntryBucket(shape, BucketKind.NamedAncestor, ancestor)
        }

        return EntryBucket(shape, BucketKind.Residual, RESIDUAL_KEY)
    }

    private fun namedKeys(
        summaries: List<FunctionSummary>,
        keys: FunctionTypeKeys,
    ): Set<String> {

        if (limits.grouping == EntryGrouping.Shape) {
            return emptySet()
        }

        val named = HashSet<String>()
        for (summary in summaries) {
            for (type in summary.indirectTypes) {
                named += keys.key(type)
            }
        }

        return named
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

    private enum class BucketKind {
        NamedType,
        NamedAncestor,
        Residual,
    }

    private data class EntryBucket(
        val shape: EntryShape,
        val kind: BucketKind,
        val key: String,
    )

    private class FunctionTypeKeys(
        private val types: List<DefinedType>,
        private val canonical: CanonicalFunctionTypes,
    ) {

        private val keys = arrayOfNulls<String>(types.size)

        fun key(type: Int): String {
            return keys[type] ?: canonical.key(checkNotNull(types[type].functionType()) { "type $type is not a function type" })
                .also { key -> keys[type] = key }
        }

        fun nearestAncestor(
            type: Int,
            named: Set<String>,
        ): String? {

            var current = types[type]
            while (true) {
                val parent = current.subType().superTypes.singleOrNull() ?: return null
                current = resolveDefinedType(parent, types, current)
                val key = key(current.typeIndex)
                if (key in named) {
                    return key
                }
            }
        }
    }

    private companion object {
        const val NO_GROUP = -1
        const val RESIDUAL_KEY = ""
    }
}
