package io.github.charlietap.chasm.compiler.backend.jvm.size

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.compiler.backend.jvm.abi.ART_ESTIMATED_METHOD_UNITS
import io.github.charlietap.chasm.compiler.backend.jvm.abi.MAX_SHORT_BRANCH_METHOD_BYTES

@InternalChasmApi
data class DexUnitSizeCounter(
    override val limit: Int = ART_ESTIMATED_METHOD_UNITS,
) : SizeCounter {

    override val dispatcherLimit: Int = limit

    override val chunkOverhead: Int = 220

    override fun total(
        bytes: Int,
        dexUnits: Int,
    ): Int {
        return maxOf(dexUnits, scaled(bytes))
    }

    override fun describe(size: Int): String {
        return "$size estimated DEX code units"
    }

    private fun scaled(bytes: Int): Int {
        return ((bytes.toLong() * limit + MAX_SHORT_BRANCH_METHOD_BYTES - 1) / MAX_SHORT_BRANCH_METHOD_BYTES).toInt()
    }
}

internal fun operandlessUnits(opcode: Int): Int {
    return OPERANDLESS_INSTRUCTION_DEX_UNITS[opcode].toInt()
}

internal fun intUnits(value: Int): Int {
    return when (value) {
        in -8..7 -> 1
        in Short.MIN_VALUE..Short.MAX_VALUE -> 2
        else -> 3
    }
}

internal fun longUnits(value: Long): Int {
    return when (value) {
        in Short.MIN_VALUE..Short.MAX_VALUE -> 2
        in Int.MIN_VALUE..Int.MAX_VALUE -> 3
        else -> 5
    }
}

internal fun invokeUnits(descriptor: String): Int {
    return if (descriptor.endsWith(")V")) 3 else 4
}

internal fun tableSwitchUnits(targets: Int): Int {
    return 7 + 2 * targets
}

internal fun lookupSwitchUnits(targets: Int): Int {
    return 5 + 4 * targets
}

internal const val VAR_UNITS = 0

internal const val INCREMENT_UNITS = 2

internal const val FIELD_UNITS = 2

internal const val TYPE_UNITS = 2

internal const val NEW_ARRAY_UNITS = 2

internal const val FLOAT_UNITS = 3

internal const val DOUBLE_UNITS = 5

internal const val STRING_UNITS = 2

internal const val GOTO_UNITS = 1

internal const val BRANCH_UNITS = 2

internal const val TERMINATOR_UNITS = 1

private const val ACONST_NULL = 0x01
private const val ICONST_5 = 0x08
private const val LCONST_0 = 0x09
private const val LCONST_1 = 0x0A
private const val FCONST_0 = 0x0B
private const val FCONST_2 = 0x0D
private const val DCONST_0 = 0x0E
private const val DCONST_1 = 0x0F
private const val IALOAD = 0x2E
private const val SALOAD = 0x35
private const val IASTORE = 0x4F
private const val SASTORE = 0x56
private const val IADD = 0x60
private const val LXOR = 0x83
private const val INEG = 0x74
private const val DNEG = 0x77
private const val I2L = 0x85
private const val I2S = 0x93
private const val LCMP = 0x94
private const val DCMPG = 0x98
private const val IRETURN = 0xAC
private const val RETURN = 0xB1
private const val ARRAYLENGTH = 0xBE
private const val ATHROW = 0xBF
private const val MONITOREXIT = 0xC3

private val OPERANDLESS_INSTRUCTION_DEX_UNITS = ByteArray(MONITOREXIT + 1).apply {
    fill(1, ACONST_NULL, ICONST_5 + 1)
    fill(2, LCONST_0, LCONST_1 + 1)
    fill(3, FCONST_0, FCONST_2 + 1)
    fill(5, DCONST_0, DCONST_1 + 1)
    fill(2, IALOAD, SALOAD + 1)
    fill(2, IASTORE, SASTORE + 1)
    fill(2, IADD, LXOR + 1)
    fill(1, INEG, DNEG + 1)
    fill(1, I2L, I2S + 1)
    fill(2, LCMP, DCMPG + 1)
    fill(1, IRETURN, RETURN + 1)
    fill(1, ARRAYLENGTH, ATHROW + 1)
}
