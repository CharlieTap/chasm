package io.github.charlietap.chasm.runtime.type

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.type.table.RTT
import io.github.charlietap.chasm.type.table.TypeCode
import io.github.charlietap.chasm.type.table.TypeWord
import kotlin.jvm.JvmInline

@InternalChasmApi
@JvmInline
value class ReferenceTypeTest private constructor(
    private val encoding: Int,
) {
    val nullable: Boolean
        get() = encoding and NULLABLE_MASK != 0

    val isConcrete: Boolean
        get() = encoding and CONCRETE_MASK != 0

    val rtt: RTT
        get() = RTT(encoding and PAYLOAD_MASK)

    val acceptedReferenceTags: Int
        get() = encoding and PAYLOAD_MASK

    @InternalChasmApi
    companion object {

        fun from(type: TypeWord): ReferenceTypeTest {

            val payload = if (type.isConcrete) CONCRETE_MASK or type.id else acceptedTags(type.code)

            return ReferenceTypeTest(payload or if (type.isNullable) NULLABLE_MASK else 0)
        }

        private fun acceptedTags(code: Int): Int {
            return when (code) {
                TypeCode.FUNC -> FUNCTION_TAG
                TypeCode.EXTERN -> EXTERN_TAG
                TypeCode.EXN -> EXCEPTION_TAG
                TypeCode.ANY -> I31_TAG or STRUCT_TAG or ARRAY_TAG or HOST_TAG
                TypeCode.EQ -> I31_TAG or STRUCT_TAG or ARRAY_TAG
                TypeCode.STRUCT -> STRUCT_TAG
                TypeCode.ARRAY -> ARRAY_TAG
                TypeCode.I31 -> I31_TAG
                else -> NO_TAGS
            }
        }

        private const val NULLABLE_MASK = Int.MIN_VALUE
        private const val CONCRETE_MASK = 1 shl 30
        private const val PAYLOAD_MASK = CONCRETE_MASK - 1

        private const val NO_TAGS = 0
        private const val I31_TAG = 1 shl 2
        private const val STRUCT_TAG = 1 shl 3
        private const val ARRAY_TAG = 1 shl 4
        private const val FUNCTION_TAG = 1 shl 5
        private const val HOST_TAG = 1 shl 6
        private const val EXCEPTION_TAG = 1 shl 7
        private const val EXTERN_TAG = 1 shl 8
    }
}
