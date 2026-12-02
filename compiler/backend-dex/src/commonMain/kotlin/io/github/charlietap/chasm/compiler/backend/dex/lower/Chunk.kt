package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.compiler.backend.shape.ContinuationIds

internal class Chunk(
    val start: Int,
    val end: Int,
    val entries: IntArray,
    private val continuations: ContinuationIds,
    val spills: BooleanArray? = null,
    val constants: BooleanArray? = null,
    val usesMemory: Boolean = true,
    val reloads: BooleanArray? = null,
    val mixed: IntArray = NO_SLOTS,
) {
    val exits = LinkedHashSet<Int>()

    val dynamicExits = LinkedHashSet<Int>()

    fun continuation(target: Int): Int {

        val id = continuations.id(target)
        check(id >= 0) { "no continuation for $target" }

        return id
    }

    var leavesAnywhere = false

    operator fun contains(
        position: Int,
    ): Boolean = position in start until end

    companion object {
        const val RETURN = -1

        const val LEAVE_WITHOUT_RESULT = -2

        private val NO_SLOTS = IntArray(0)
    }
}
