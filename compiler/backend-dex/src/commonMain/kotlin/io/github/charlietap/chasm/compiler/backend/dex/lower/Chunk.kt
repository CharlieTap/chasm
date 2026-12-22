package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.compiler.backend.shape.ChunkPaths
import io.github.charlietap.chasm.compiler.backend.shape.ContinuationIds
import io.github.charlietap.chasm.compiler.backend.shape.SlotSet

internal class Chunk(
    val start: Int,
    val end: Int,
    val entries: IntArray,
    private val continuations: ContinuationIds,
    val paths: ChunkPaths,
    val mixed: SlotSet,
    val constants: BooleanArray,
    val usesMemory: Boolean,
) {
    val positions: IntRange = start until end

    val exits = LinkedHashSet<Int>()

    val dynamicExits = LinkedHashSet<Int>()

    fun continuation(target: Int): Int {

        val id = continuations.id(target)
        check(id >= 0) { "no continuation for $target" }

        return id
    }

    operator fun contains(position: Int): Boolean {
        return position in positions
    }

    companion object {
        const val RETURN = -1

        const val LEAVE_WITHOUT_RESULT = -2
    }
}
