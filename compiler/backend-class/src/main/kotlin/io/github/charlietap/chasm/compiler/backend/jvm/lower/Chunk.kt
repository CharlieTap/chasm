package io.github.charlietap.chasm.compiler.backend.jvm.lower

import io.github.charlietap.chasm.compiler.backend.shape.ChunkPaths
import io.github.charlietap.chasm.compiler.backend.shape.ContinuationIds
import io.github.charlietap.chasm.compiler.backend.shape.SlotSet
import io.github.charlietap.klaas.Label

internal class Chunk(
    val start: Int,
    val end: Int,
    val entries: IntArray,
    private val continuations: ContinuationIds,
    val resetsSlots: Boolean,
    private val emit: Emitter,
    val paths: ChunkPaths,
    val protects: Boolean,
) {
    val positions: IntRange = start until end

    val exits = LinkedHashMap<Int, Label>()

    val dynamicExits = LinkedHashSet<Int>()

    val saveLabels = LinkedHashMap<SlotSet, Label>()

    val endMarker = emit.label()

    operator fun contains(position: Int): Boolean {
        return position in positions
    }

    fun exit(
        position: Int,
    ): Label = exits.getOrPut(position) { emit.label() }

    fun saveLabel(slots: SlotSet): Label {
        return saveLabels.getOrPut(slots) { emit.label() }
    }

    fun continuation(
        position: Int,
    ): Int {

        val id = continuations.id(position)
        check(id >= 0) { "no continuation for $position" }

        return id
    }

    companion object {
        const val RETURN = -1

        const val LEAVE_WITHOUT_RESULT = -2

        const val DYNAMIC_EXIT_BASE = -3
    }
}
