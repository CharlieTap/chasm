package io.github.charlietap.chasm.compiler.backend.module

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.TypeIndex
import io.github.charlietap.chasm.compiler.backend.abi.GeneratedClassNames
import io.github.charlietap.chasm.compiler.backend.abi.MAX_PARAMETERS
import io.github.charlietap.chasm.compiler.backend.abi.MethodRef
import io.github.charlietap.chasm.compiler.backend.abi.signatureKey
import io.github.charlietap.chasm.compiler.backend.abi.typedCall
import io.github.charlietap.chasm.compiler.backend.analysis.FunctionSummary
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.function.SignatureId
import io.github.charlietap.chasm.compiler.backend.function.SignatureIds
import io.github.charlietap.chasm.type.table.CanonicalFunctionType

@InternalChasmApi
class SignaturePlan internal constructor(
    private val classes: List<String>,
    private val types: List<CanonicalFunctionType>,
    private val byType: IntArray,
    private val reference: String,
) {

    val count: Int = classes.size

    val ids = SignatureIds(byType)

    fun id(type: TypeIndex): SignatureId {
        return SignatureId(byType[type.index])
    }

    fun signatureClass(id: SignatureId): String {
        return classes[id.index]
    }

    fun type(id: SignatureId): CanonicalFunctionType {
        return types[id.index]
    }

    fun typedCall(id: SignatureId): MethodRef {
        return typedCall(classes[id.index], types[id.index], reference)
    }
}

@InternalChasmApi
class SignaturePlanner(
    private val names: GeneratedClassNames,
    private val reference: String,
) {

    fun plan(
        spaces: ModuleIndexSpaces,
        summaries: List<FunctionSummary>,
    ): SignaturePlan {

        val idsByKey = LinkedHashMap<String, Int>()
        val types = ArrayList<CanonicalFunctionType>()
        val seen = BooleanArray(spaces.typeCount)
        for (summary in summaries) {
            for (typeIndex in summary.indirectTypes) {
                if (seen[typeIndex]) {
                    continue
                }
                seen[typeIndex] = true
                val type = spaces.functionType(TypeIndex(typeIndex))
                if (type.parameters.size > MAX_PARAMETERS) {
                    continue
                }
                idsByKey.getOrPut(signatureKey(type, reference)) { types.size.also { types += type } }
            }
        }

        val byType = IntArray(spaces.typeCount) { type ->
            val index = TypeIndex(type)
            if (spaces.isFunctionType(index)) idsByKey[signatureKey(spaces.functionType(index), reference)] ?: SignatureId.NONE else SignatureId.NONE
        }

        return SignaturePlan(List(types.size, names::signature), types, byType, reference)
    }
}
