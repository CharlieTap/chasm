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
        get() = !isReference && (code == I8 || code == I16)

    val isUnknown: Boolean
        get() = isConcrete && id == UNKNOWN_ID

    val id: Int
        get() = bits and PAYLOAD

    val code: Int
        get() = bits and PAYLOAD

    val kind: WordKind
        get() = when {
            isConcrete -> WordKind.ConcreteReference
            isReference -> WordKind.AbstractReference
            code == BOTTOM -> WordKind.Bottom
            code == V128 -> WordKind.Vector
            code == I8 || code == I16 -> WordKind.Packed
            else -> WordKind.Number
        }

    val storage: TypeWord
        get() = TypeWord(bits and MUTABLE.inv())

    val unpacked: TypeWord
        get() = if (isPacked) I32_WORD else storage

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
        const val REFERENCE = 1 shl 30
        const val NULLABLE = 1 shl 29
        const val CONCRETE = 1 shl 28
        const val MUTABLE = 1 shl 27
        const val PAYLOAD = MUTABLE - 1

        const val MAX_ID = PAYLOAD - 1
        const val UNKNOWN_ID = PAYLOAD

        const val BOTTOM = 0x01
        const val I32 = 0x7F
        const val I64 = 0x7E
        const val F32 = 0x7D
        const val F64 = 0x7C
        const val V128 = 0x7B
        const val I8 = 0x78
        const val I16 = 0x77

        const val NO_EXN = 0x74
        const val NO_FUNC = 0x73
        const val NO_EXTERN = 0x72
        const val NONE = 0x71
        const val FUNC = 0x70
        const val EXTERN = 0x6F
        const val ANY = 0x6E
        const val EQ = 0x6D
        const val I31 = 0x6C
        const val STRUCT = 0x6B
        const val ARRAY = 0x6A
        const val EXN = 0x69

        val Absent = TypeWord(0)
        val Bottom = TypeWord(BOTTOM)
        val I32_WORD = TypeWord(I32)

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
