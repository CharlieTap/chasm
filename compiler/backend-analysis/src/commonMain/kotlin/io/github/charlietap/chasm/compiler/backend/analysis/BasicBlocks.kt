package io.github.charlietap.chasm.compiler.backend.analysis

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction

@InternalChasmApi
class BasicBlocks(
    val leaders: IntArray,
    val blockAt: IntArray,
) {
    fun end(block: Int): Int {
        return if (block + 1 < leaders.size) leaders[block + 1] else blockAt.size
    }

    internal fun splitLongerThan(limit: Int): BasicBlocks {

        var added = 0
        for (block in leaders.indices) {
            added += (end(block) - leaders[block] - 1) / limit
        }
        if (added == 0) {
            return this
        }

        val splitLeaders = IntArray(leaders.size + added)
        val splitBlockAt = IntArray(blockAt.size)
        var next = 0
        for (block in leaders.indices) {

            val end = end(block)
            var start = leaders[block]

            while (start < end) {
                val stop = minOf(start + limit, end)
                splitLeaders[next] = start
                splitBlockAt.fill(next, start, stop)
                next++
                start = stop
            }
        }

        return BasicBlocks(splitLeaders, splitBlockAt)
    }
}

internal fun controlFlowBlocks(
    jumps: JumpTable,
    function: CirFunction,
): BasicBlocks {

    val size = function.instructions.size
    val isLeader = BooleanArray(size + 1)
    isLeader[0] = true

    for (position in 0 until size) {
        for (edge in jumps.start[position] until jumps.end(position)) {
            isLeader[jumps.targets[edge]] = true
        }
        if (jumps.end(position) > jumps.start[position] || !jumps.fallsThrough[position]) {
            isLeader[position + 1] = true
        }
    }

    function.exceptions?.regions.orEmpty().forEach { region ->
        isLeader[region.start.index] = true
        isLeader[region.end.index] = true
        region.catches.forEach { handler -> isLeader[handler.target.index] = true }
    }

    return basicBlocks(isLeader, size)
}

@InternalChasmApi
fun basicBlocks(
    isLeader: BooleanArray,
    size: Int,
): BasicBlocks {

    var blocks = 0
    for (position in 0 until size) {
        if (isLeader[position]) {
            blocks++
        }
    }

    val leaders = IntArray(blocks)
    val blockAt = IntArray(size)
    var block = -1
    for (position in 0 until size) {
        if (isLeader[position]) {
            leaders[++block] = position
        }
        blockAt[position] = block
    }

    return BasicBlocks(leaders, blockAt)
}
