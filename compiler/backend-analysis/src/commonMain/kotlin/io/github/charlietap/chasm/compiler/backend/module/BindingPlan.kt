package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.abi.DATA_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.ELEMENT_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.FUNCTION_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.GLOBAL_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.MANAGED_FUNCTION
import io.github.charlietap.chasm.compiler.backend.abi.MEMORY_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.MODULE_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.REFERENCE_GLOBAL
import io.github.charlietap.chasm.compiler.backend.abi.REFERENCE_SEGMENT
import io.github.charlietap.chasm.compiler.backend.abi.REFERENCE_TABLE
import io.github.charlietap.chasm.compiler.backend.abi.RTT_TYPE
import io.github.charlietap.chasm.compiler.backend.abi.Resource
import io.github.charlietap.chasm.compiler.backend.abi.TABLE_INSTANCE
import io.github.charlietap.chasm.compiler.backend.abi.UNSAFE_TYPE
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionCensus
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.ResourceKey
import io.github.charlietap.chasm.compiler.backend.analysis.setBit

@InternalChasmApi
class BoundField(
    val ordinal: Int,
    val part: Int,
    val name: String,
    val descriptor: String,
)

@InternalChasmApi
class BindingLimits(
    val fieldsPerClass: Int,
    val fieldsPerMethod: Int,
)

@InternalChasmApi
class BindingPlan(
    spaces: ModuleIndexSpaces,
    private val bridged: FunctionCensus,
    private val referenced: FunctionCensus,
    val limits: BindingLimits,
) {

    private val firstMemory = FIRST_DECLARATION_ORDINAL
    private val firstGlobal = firstMemory + spaces.memoryCount
    private val firstTable = firstGlobal + spaces.globalCount
    private val firstFunction = firstTable + spaces.tableCount
    private val firstElement = firstFunction + bridged.count
    private val firstData = firstElement + spaces.elementCount
    private val firstFunctionObject = firstData + spaces.dataCount
    private val firstReferenceGlobal = firstFunctionObject + referenced.count
    private val firstReferenceTable = firstReferenceGlobal + spaces.globalCount
    private val firstReferenceSegment = firstReferenceTable + spaces.tableCount
    private val firstRtt = firstReferenceSegment + spaces.elementCount
    private val firstRuntimeType = firstRtt + spaces.typeCount
    private val firstFunctionReference = firstRuntimeType + spaces.typeCount
    private val firstTag = firstFunctionReference + referenced.count

    val fieldCount: Int = firstTag + spaces.tagCount

    val partCount: Int = maxOf(1, (fieldCount + limits.fieldsPerClass - 1) / limits.fieldsPerClass)

    private val bridgedFunctions = censusFunctions(bridged, spaces.functionCount)

    private val referencedFunctions = censusFunctions(referenced, spaces.functionCount)

    fun field(resource: Resource): BoundField {

        val ordinal = ordinal(resource)

        return BoundField(ordinal, ordinal / limits.fieldsPerClass, fieldName(resource), bindingDescriptor(resource))
    }

    fun field(key: ResourceKey): BoundField {
        return field(key.resource())
    }

    fun resource(ordinal: Int): Resource {

        check(ordinal in 0 until fieldCount) { "binding ordinal $ordinal is outside the plan's $fieldCount fields" }

        return when {
            ordinal == INSTANCE_ORDINAL -> Resource.Instance
            ordinal == UNSAFE_ORDINAL -> Resource.Unsafe
            ordinal == BYTE_ARRAY_BASE_ORDINAL -> Resource.ByteArrayBase
            ordinal < firstGlobal -> Resource.Memory(ordinal - firstMemory)
            ordinal < firstTable -> Resource.Global(ordinal - firstGlobal)
            ordinal < firstFunction -> Resource.Table(ordinal - firstTable)
            ordinal < firstElement -> Resource.Function(bridgedFunctions[ordinal - firstFunction])
            ordinal < firstData -> Resource.Element(ordinal - firstElement)
            ordinal < firstFunctionObject -> Resource.Data(ordinal - firstData)
            ordinal < firstReferenceGlobal -> Resource.FunctionObject(referencedFunctions[ordinal - firstFunctionObject])
            ordinal < firstReferenceTable -> Resource.ReferenceGlobal(ordinal - firstReferenceGlobal)
            ordinal < firstReferenceSegment -> Resource.ReferenceTable(ordinal - firstReferenceTable)
            ordinal < firstRtt -> Resource.ReferenceSegment(ordinal - firstReferenceSegment)
            ordinal < firstRuntimeType -> Resource.Rtt(ordinal - firstRtt)
            ordinal < firstFunctionReference -> Resource.RuntimeType(ordinal - firstRuntimeType)
            ordinal < firstTag -> Resource.FunctionReference(referencedFunctions[ordinal - firstFunctionReference])
            else -> Resource.TagAddress(ordinal - firstTag)
        }
    }

    fun ordinal(resource: Resource): Int {
        return when (resource) {
            Resource.Instance -> INSTANCE_ORDINAL
            Resource.Unsafe -> UNSAFE_ORDINAL
            Resource.ByteArrayBase -> BYTE_ARRAY_BASE_ORDINAL
            is Resource.Memory -> rangeOrdinal(firstMemory, resource.index, firstGlobal, resource)
            is Resource.Global -> rangeOrdinal(firstGlobal, resource.index, firstTable, resource)
            is Resource.Table -> rangeOrdinal(firstTable, resource.index, firstFunction, resource)
            is Resource.Function -> firstFunction + censusOrdinal(bridged, resource.index, resource)
            is Resource.Element -> rangeOrdinal(firstElement, resource.index, firstData, resource)
            is Resource.Data -> rangeOrdinal(firstData, resource.index, firstFunctionObject, resource)
            is Resource.FunctionObject -> firstFunctionObject + censusOrdinal(referenced, resource.index, resource)
            is Resource.ReferenceGlobal -> rangeOrdinal(firstReferenceGlobal, resource.index, firstReferenceTable, resource)
            is Resource.ReferenceTable -> rangeOrdinal(firstReferenceTable, resource.index, firstReferenceSegment, resource)
            is Resource.ReferenceSegment -> rangeOrdinal(firstReferenceSegment, resource.index, firstRtt, resource)
            is Resource.Rtt -> rangeOrdinal(firstRtt, resource.typeIndex, firstRuntimeType, resource)
            is Resource.RuntimeType -> rangeOrdinal(firstRuntimeType, resource.typeIndex, firstFunctionReference, resource)
            is Resource.FunctionReference -> firstFunctionReference + censusOrdinal(referenced, resource.index, resource)
            is Resource.TagAddress -> rangeOrdinal(firstTag, resource.index, fieldCount, resource)
            is Resource.ExceptionTable -> error("$resource is not bound")
        }
    }

    private fun fieldName(resource: Resource): String {
        return when (resource) {
            Resource.Instance -> "instance"
            Resource.Unsafe -> "unsafe"
            Resource.ByteArrayBase -> "byteArrayBase"
            is Resource.Memory -> "memory${resource.index}"
            is Resource.Global -> "global${resource.index}"
            is Resource.Table -> "table${resource.index}"
            is Resource.Function -> "function${resource.index}"
            is Resource.Element -> "element${resource.index}"
            is Resource.Data -> "data${resource.index}"
            is Resource.FunctionObject -> "functionObject${resource.index}"
            is Resource.ReferenceGlobal -> "referenceGlobal${resource.index}"
            is Resource.ReferenceTable -> "referenceTable${resource.index}"
            is Resource.ReferenceSegment -> "referenceSegment${resource.index}"
            is Resource.Rtt -> "rtt${resource.typeIndex}"
            is Resource.RuntimeType -> "type${resource.typeIndex}"
            is Resource.FunctionReference -> "reference${resource.index}"
            is Resource.TagAddress -> "tag${resource.index}"
            is Resource.ExceptionTable -> error("$resource is not bound")
        }
    }

    private fun rangeOrdinal(
        base: Int,
        index: Int,
        end: Int,
        resource: Resource,
    ): Int {

        val ordinal = base + index
        check(index >= 0 && ordinal < end) { "$resource is outside the module's declarations" }

        return ordinal
    }

    private fun censusOrdinal(
        census: FunctionCensus,
        function: Int,
        resource: Resource,
    ): Int {

        val ordinal = census.ordinal(function)
        check(ordinal != FunctionCensus.NOT_INCLUDED) { "$resource is outside its function census" }

        return ordinal
    }

    private fun censusFunctions(
        census: FunctionCensus,
        functionCount: Int,
    ): IntArray {

        val firstFunction = IntArray(census.count)
        for (function in 0 until functionCount) {
            val ordinal = census.ordinal(function)
            if (ordinal != FunctionCensus.NOT_INCLUDED) {
                firstFunction[ordinal] = function
            }
        }

        return firstFunction
    }

    private companion object {
        const val INSTANCE_ORDINAL = 0
        const val UNSAFE_ORDINAL = 1
        const val BYTE_ARRAY_BASE_ORDINAL = 2
        const val FIRST_DECLARATION_ORDINAL = 3
    }
}

@InternalChasmApi
class UsedBindings(
    count: Int,
) {

    private val wordLimit = (count + Long.SIZE_BITS - 1) / Long.SIZE_BITS
    private var words = LongArray(0)
    private var firstUsedWord = wordLimit
    private var lastUsedWord = -1

    fun use(field: BoundField) {

        val word = field.ordinal / Long.SIZE_BITS
        coverWords(word, word)

        words.setBit(field.ordinal - firstUsedWord * Long.SIZE_BITS)
    }

    fun merge(other: UsedBindings) {

        if (other.lastUsedWord < 0) {
            return
        }
        coverWords(other.firstUsedWord, other.lastUsedWord)

        for (word in other.firstUsedWord..other.lastUsedWord) {
            words[word - firstUsedWord] = words[word - firstUsedWord] or other.words[word - other.firstUsedWord]
        }
    }

    fun ordinals(): IntArray {

        var count = 0
        for (word in firstUsedWord..lastUsedWord) {
            count += words[word - firstUsedWord].countOneBits()
        }

        val ordinals = IntArray(count)
        var next = 0
        for (word in firstUsedWord..lastUsedWord) {
            var bits = words[word - firstUsedWord]
            while (bits != 0L) {
                ordinals[next++] = word * Long.SIZE_BITS + bits.countTrailingZeroBits()
                bits = bits and (bits - 1)
            }
        }

        return ordinals
    }

    private fun coverWords(
        firstWord: Int,
        lastWord: Int,
    ) {

        val held = lastUsedWord >= 0
        if (held && firstWord >= firstUsedWord && lastWord < firstUsedWord + words.size) {
            lastUsedWord = maxOf(lastUsedWord, lastWord)
            return
        }

        val start = minOf(firstUsedWord, firstWord)
        val end = maxOf(lastUsedWord, lastWord)
        val widened = LongArray(minOf(wordLimit - start, maxOf(end - start + 1, words.size * 2)))
        if (held) {
            words.copyInto(widened, firstUsedWord - start, 0, lastUsedWord - firstUsedWord + 1)
        }

        words = widened
        firstUsedWord = start
        lastUsedWord = end
    }
}

@InternalChasmApi
fun bindingDescriptor(resource: Resource): String {
    return when (resource) {
        Resource.Instance -> MODULE_INSTANCE
        Resource.Unsafe -> UNSAFE_TYPE
        Resource.ByteArrayBase -> "J"
        is Resource.Memory -> MEMORY_INSTANCE
        is Resource.Global -> GLOBAL_INSTANCE
        is Resource.Table -> TABLE_INSTANCE
        is Resource.Function -> FUNCTION_INSTANCE
        is Resource.Element -> ELEMENT_INSTANCE
        is Resource.Data -> DATA_INSTANCE
        is Resource.FunctionObject -> MANAGED_FUNCTION
        is Resource.ReferenceGlobal -> REFERENCE_GLOBAL
        is Resource.ReferenceTable -> REFERENCE_TABLE
        is Resource.ReferenceSegment -> REFERENCE_SEGMENT
        is Resource.Rtt -> RTT_TYPE
        is Resource.RuntimeType -> "I"
        is Resource.FunctionReference -> "J"
        is Resource.TagAddress -> "I"
        is Resource.ExceptionTable -> error("$resource is not bound")
    }
}
