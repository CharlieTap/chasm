package io.github.charlietap.chasm.compiler.backend.function

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.cir.CirFunction
import io.github.charlietap.chasm.cir.TagIndex
import io.github.charlietap.chasm.compiler.backend.analysis.InstructionTable
import io.github.charlietap.chasm.compiler.backend.analysis.ModuleIndexSpaces
import io.github.charlietap.chasm.compiler.backend.analysis.isCall
import io.github.charlietap.chasm.compiler.backend.analysis.isTailCall
import io.github.charlietap.chasm.compiler.backend.analysis.raisesException
import io.github.charlietap.chasm.type.table.CanonicalResultType

@InternalChasmApi
class HandlerEdge(
    val region: Int,
    val target: Int,
    val tag: TagIndex?,
    val payloadSlots: IntArray,
    val payloadKinds: ByteArray,
    val referenceSlot: Int,
    val stackHeight: Int,
) {

    val carriesException: Boolean
        get() = referenceSlot != NO_SLOT

    companion object {
        const val NO_SLOT = -1
    }
}

@InternalChasmApi
class EdgeTransfers internal constructor(
    val handlers: Array<HandlerEdge>,
    @PublishedApi internal val firstHandler: IntArray,
    @PublishedApi internal val parents: IntArray,
    @PublishedApi internal val table: InstructionTable,
) {

    fun raises(position: Int): Boolean {

        if (table.innermostRegion(position) < 0) {
            return false
        }

        val instruction = table.forms.instruction(position)

        return (instruction.isCall() && !instruction.isTailCall()) || instruction.raisesException()
    }

    fun parent(region: Int): Int {
        return parents[region]
    }

    inline fun forEachHandler(
        position: Int,
        action: (HandlerEdge) -> Unit,
    ) {

        var region = table.innermostRegion(position)
        while (region >= 0) {
            forEachRegionHandler(region, action)
            region = parents[region]
        }
    }

    inline fun forEachRegionHandler(
        region: Int,
        action: (HandlerEdge) -> Unit,
    ) {
        for (index in firstHandler[region] until firstHandler[region + 1]) {
            action(handlers[index])
        }
    }
}

@InternalChasmApi
class EdgeTransfersBuilder(
    private val spaces: ModuleIndexSpaces,
) {

    fun build(
        function: CirFunction,
        table: InstructionTable,
    ): EdgeTransfers {

        val exceptionRegions = function.exceptions?.regions.orEmpty()
        if (exceptionRegions.isEmpty()) {
            return EdgeTransfers(NO_HANDLERS, NO_REGION_HANDLERS, NO_PARENTS, table)
        }

        val firstHandler = IntArray(exceptionRegions.size + 1)
        val parents = IntArray(exceptionRegions.size) { region -> exceptionRegions[region].parent ?: -1 }
        val handlers = ArrayList<HandlerEdge>()

        exceptionRegions.forEachIndexed { region, exceptionRegion ->
            firstHandler[region] = handlers.size
            exceptionRegion.catches.forEach { handler ->
                val tag = handler.tag
                val fields = if (tag == null) CanonicalResultType.Empty else spaces.tagFieldTypes(tag)
                val payloadSlots = if (handler.exceptionReference) {
                    handler.payloadSlots.copyOf(handler.payloadSlots.size - 1)
                } else {
                    handler.payloadSlots
                }
                handlers += HandlerEdge(
                    region = region,
                    target = handler.target.index,
                    tag = tag,
                    payloadSlots = payloadSlots,
                    payloadKinds = ByteArray(payloadSlots.size) { field -> SlotKindFlow.kindOf(fields[field]) },
                    referenceSlot = if (handler.exceptionReference) handler.payloadSlots.last() else HandlerEdge.NO_SLOT,
                    stackHeight = handler.stackSlots,
                )
            }
        }
        firstHandler[exceptionRegions.size] = handlers.size

        return EdgeTransfers(
            handlers = handlers.toTypedArray(),
            firstHandler = firstHandler,
            parents = parents,
            table = table,
        )
    }
}

private val NO_HANDLERS = emptyArray<HandlerEdge>()

private val NO_REGION_HANDLERS = IntArray(1)

private val NO_PARENTS = IntArray(0)

internal class CatchTransfers {

    fun apply(
        edge: HandlerEdge,
        raised: ByteArray,
        incoming: ByteArray,
        dense: IntArray,
    ) {

        raised.copyInto(incoming)
        edge.payloadSlots.forEachIndexed { field, slot ->
            if (dense[slot] >= 0) {
                incoming[dense[slot]] = edge.payloadKinds[field]
            }
        }

        val reference = edge.referenceSlot
        if (reference != HandlerEdge.NO_SLOT && dense[reference] >= 0) {
            incoming[dense[reference]] = SlotKindFlow.OBJECT
        }
    }
}
