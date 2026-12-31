package io.github.charlietap.chasm.compiler.backend.abi

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.table.CanonicalFunctionType
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord

@InternalChasmApi
const val OBJECT_TYPE = "Ljava/lang/Object;"

internal const val MAX_PARAMETERS = 100

private const val DEPTH = "I"
private const val ARGUMENTS = "[J"
private const val REFERENCE_ARGUMENTS = "[Ljava/lang/Object;"

@InternalChasmApi
fun descriptorWords(
    descriptor: String,
) = if (descriptor == "J" || descriptor == "D") 2 else 1

@InternalChasmApi
fun internalName(
    descriptor: String,
): String {

    if (descriptor.startsWith("[")) {
        return descriptor
    }

    val start = if (descriptor.startsWith("L")) 1 else 0
    val end = if (descriptor.endsWith(";")) descriptor.length - 1 else descriptor.length

    return descriptor.substring(start, end)
}

@InternalChasmApi
fun binaryName(
    descriptor: String,
) = internalName(descriptor).replace('/', '.')

@InternalChasmApi
fun valueDescriptor(
    type: TypeWord,
    reference: String = "J",
): String = when (type.bits) {
    TypeCode.I32 -> "I"
    TypeCode.F32 -> "F"
    TypeCode.F64 -> "D"
    else -> if (type.isReference) reference else "J"
}

@InternalChasmApi
fun returnDescriptor(
    type: CanonicalFunctionType,
    reference: String = "J",
): String = when (type.results.size) {
    0 -> "V"
    1 -> valueDescriptor(type.results[0], reference)
    else -> "[J"
}

@InternalChasmApi
fun signatureKey(
    type: CanonicalFunctionType,
    reference: String = "J",
): String = functionParameters(type, reference).joinToString("") + returnDescriptor(type, reference)

internal fun functionParameters(
    type: CanonicalFunctionType,
    reference: String = "J",
): List<String> = parameters(type, leading = 0, reference)

@InternalChasmApi
fun takesArgumentArray(
    type: CanonicalFunctionType,
): Boolean = type.parameters.size > MAX_PARAMETERS

@InternalChasmApi
fun takesReferenceArray(
    type: CanonicalFunctionType,
    reference: String,
): Boolean = reference != "J" && takesArgumentArray(type) && type.parameters.any { parameter -> parameter.isReference }

@InternalChasmApi
fun argumentWords(
    type: CanonicalFunctionType,
    reference: String = "J",
): Int {

    if (takesArgumentArray(type)) {
        return if (takesReferenceArray(type, reference)) 2 else 1
    }

    val parameters = type.parameters
    var words = 0
    for (index in 0 until parameters.size) {
        words += descriptorWords(valueDescriptor(parameters[index], reference))
    }
    return words
}

@InternalChasmApi
fun staticParameters(
    type: CanonicalFunctionType,
    binding: String,
    reference: String = "J",
): List<String> = if (takesReferenceArray(type, reference)) {
    listOf(binding, CONTEXT_TYPE, DEPTH, ARGUMENTS, REFERENCE_ARGUMENTS)
} else if (takesArgumentArray(type)) {
    listOf(binding, CONTEXT_TYPE, DEPTH, ARGUMENTS)
} else {
    parameters(type, leading = 1, reference).also { parameters -> parameters[0] = binding }
}

private fun parameters(
    type: CanonicalFunctionType,
    leading: Int,
    reference: String,
): MutableList<String> {
    val types = type.parameters
    val parameters = ArrayList<String>(leading + 2 + types.size)
    repeat(leading) { parameters.add("") }
    parameters.add(CONTEXT_TYPE)
    parameters.add(DEPTH)
    for (index in 0 until types.size) parameters.add(valueDescriptor(types[index], reference))
    return parameters
}
