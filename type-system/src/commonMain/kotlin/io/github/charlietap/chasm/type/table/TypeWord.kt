package io.github.charlietap.chasm.type.table

import io.github.charlietap.chasm.InternalChasmApi
import kotlin.jvm.JvmInline

@InternalChasmApi
@JvmInline
value class TypeWord(val bits: Int) {

    val isReference: Boolean
        get() = (bits and REFERENCE) != 0

    val isNullable: Boolean
        get() = (bits and NULLABLE) != 0

    val isConcrete: Boolean
        get() = (bits and CONCRETE) != 0

    val isMutable: Boolean
        get() = (bits and MUTABLE) != 0

    val isPacked: Boolean
        get() = !isReference && (code == TypeCode.I8 || code == TypeCode.I16)

    val isUnknown: Boolean
        get() = isConcrete && id == UNKNOWN_ID

    val id: Int
        get() = bits and PAYLOAD

    val code: Int
        get() = bits and PAYLOAD

    val isNumber: Boolean
        get() = !isReference && code in TypeCode.F64..TypeCode.I32

    val storage: TypeWord
        get() = TypeWord(bits and MUTABLE.inv())

    val unpacked: TypeWord
        get() = if (isPacked) I32 else storage

    fun mutable(): TypeWord {
        return TypeWord(bits or MUTABLE)
    }

    fun nullable(): TypeWord {
        return TypeWord(bits or NULLABLE)
    }

    fun nonNull(): TypeWord {
        return TypeWord(bits and NULLABLE.inv())
    }

    fun withId(id: Int): TypeWord {
        return TypeWord((bits and PAYLOAD.inv()) or id)
    }

    @InternalChasmApi
    companion object {
        internal const val REFERENCE = 1 shl 30
        internal const val NULLABLE = 1 shl 29
        internal const val CONCRETE = 1 shl 28
        internal const val MUTABLE = 1 shl 27
        internal const val PAYLOAD = MUTABLE - 1

        const val MAX_ID = PAYLOAD - 1
        const val UNKNOWN_ID = PAYLOAD

        val Absent = TypeWord(0)
        val Bottom = TypeWord(TypeCode.BOTTOM)

        val I32 = TypeWord(TypeCode.I32)
        val I64 = TypeWord(TypeCode.I64)
        val F32 = TypeWord(TypeCode.F32)
        val F64 = TypeWord(TypeCode.F64)
        val V128 = TypeWord(TypeCode.V128)
        val I8 = TypeWord(TypeCode.I8)
        val I16 = TypeWord(TypeCode.I16)

        fun number(code: Int): TypeWord {
            return TypeWord(code)
        }

        fun abstract(
            code: Int,
            nullable: Boolean,
        ): TypeWord {
            val nullability = if (nullable) NULLABLE else 0
            return TypeWord(REFERENCE or nullability or code)
        }

        fun concrete(
            id: Int,
            nullable: Boolean,
        ): TypeWord {
            val nullability = if (nullable) NULLABLE else 0
            return TypeWord(REFERENCE or CONCRETE or nullability or id)
        }
    }
}
