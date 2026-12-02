package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.compiler.backend.function.MethodSizes

internal class UnitCounter(
    instructions: Int,
    private val inlineAccesses: BooleanArray,
) {

    private val before = IntArray(instructions + 1)

    private var inlineAccess = 0

    var position = NOT_ENTERED
        private set

    fun enter(
        position: Int,
        codeUnits: Int,
    ) {

        val previous = this.position
        if (previous != NOT_ENTERED && previous < inlineAccesses.size && inlineAccesses[previous]) {
            inlineAccess += codeUnits - before[previous]
        }
        before[position] = codeUnits
        this.position = position
    }

    val measuredPositions: Int
        get() = if (position == NOT_ENTERED) 0 else position

    fun sizes(total: Int): MethodSizes {
        return MethodSizes(total, before.copyOf(), inlineAccess)
    }

    fun sizes(): MethodSizes {

        val reached = if (position == NOT_ENTERED) 0 else before[position]

        return sizes(reached)
    }

    private companion object {
        const val NOT_ENTERED = -1
    }
}
