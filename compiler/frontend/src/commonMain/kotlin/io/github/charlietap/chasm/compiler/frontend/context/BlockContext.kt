package io.github.charlietap.chasm.compiler.frontend.context

import io.github.charlietap.chasm.compiler.frontend.emptyIntArray
import io.github.charlietap.chasm.compiler.frontend.program.ProgramTarget
import io.github.charlietap.chasm.type.table.CanonicalResultType

internal class BlockContext(
    var kind: BlockKind,
    var baseHeight: Int,
    var branchSlots: IntArray,
    var resultSlots: IntArray,
    var parameterSlots: IntArray,
    var branchTypes: CanonicalResultType,
    var resultTypes: CanonicalResultType,
    var parameterTypes: CanonicalResultType,
    var branchTarget: ProgramTarget,
    var continuationTarget: ProgramTarget,
) {
    var inert = false
    var reachedByBranch = false
    var elseTarget = continuationTarget
    var entryFrameHeight = 0
    var inElse = false
    var thenReachable = false
    var thenReachableFromCondition = true
    var elseReachableFromCondition = true

    fun reset(
        kind: BlockKind,
        baseHeight: Int,
        branchSlots: IntArray,
        resultSlots: IntArray,
        parameterSlots: IntArray,
        branchTypes: CanonicalResultType,
        resultTypes: CanonicalResultType,
        parameterTypes: CanonicalResultType,
        branchTarget: ProgramTarget,
        continuationTarget: ProgramTarget,
    ): BlockContext {
        this.kind = kind
        this.baseHeight = baseHeight
        this.branchSlots = branchSlots
        this.resultSlots = resultSlots
        this.parameterSlots = parameterSlots
        this.branchTypes = branchTypes
        this.resultTypes = resultTypes
        this.parameterTypes = parameterTypes
        this.branchTarget = branchTarget
        this.continuationTarget = continuationTarget
        inert = false
        reachedByBranch = false
        elseTarget = continuationTarget
        entryFrameHeight = 0
        inElse = false
        thenReachable = false
        thenReachableFromCondition = true
        elseReachableFromCondition = true
        return this
    }

    fun resetInert(kind: BlockKind): BlockContext {
        reset(
            kind = kind,
            baseHeight = 0,
            branchSlots = emptyIntArray,
            resultSlots = emptyIntArray,
            parameterSlots = emptyIntArray,
            branchTypes = CanonicalResultType.Empty,
            resultTypes = CanonicalResultType.Empty,
            parameterTypes = CanonicalResultType.Empty,
            branchTarget = inertProgramTarget,
            continuationTarget = inertProgramTarget,
        )
        inert = true
        return this
    }
}

internal class ControlStack(
    private val pool: ObjectPool<BlockContext> = ObjectPool(),
) : AbstractList<BlockContext>() {

    override var size: Int = 0
        private set

    override fun get(index: Int): BlockContext {
        checkElementIndex(index, size)
        return pool[index]
    }

    fun push(
        kind: BlockKind,
        baseHeight: Int,
        branchSlots: IntArray,
        resultSlots: IntArray,
        parameterSlots: IntArray,
        branchTypes: CanonicalResultType,
        resultTypes: CanonicalResultType,
        parameterTypes: CanonicalResultType,
        branchTarget: ProgramTarget,
        continuationTarget: ProgramTarget,
    ): BlockContext {
        val block = if (size < pool.size) {
            pool[size].reset(
                kind = kind,
                baseHeight = baseHeight,
                branchSlots = branchSlots,
                resultSlots = resultSlots,
                parameterSlots = parameterSlots,
                branchTypes = branchTypes,
                resultTypes = resultTypes,
                parameterTypes = parameterTypes,
                branchTarget = branchTarget,
                continuationTarget = continuationTarget,
            )
        } else {
            BlockContext(
                kind = kind,
                baseHeight = baseHeight,
                branchSlots = branchSlots,
                resultSlots = resultSlots,
                parameterSlots = parameterSlots,
                branchTypes = branchTypes,
                resultTypes = resultTypes,
                parameterTypes = parameterTypes,
                branchTarget = branchTarget,
                continuationTarget = continuationTarget,
            ).also(pool::add)
        }
        size++
        return block
    }

    fun pushInert(kind: BlockKind): BlockContext {
        val block = if (size < pool.size) {
            pool[size].resetInert(kind)
        } else {
            BlockContext(
                kind = kind,
                baseHeight = 0,
                branchSlots = emptyIntArray,
                resultSlots = emptyIntArray,
                parameterSlots = emptyIntArray,
                branchTypes = CanonicalResultType.Empty,
                resultTypes = CanonicalResultType.Empty,
                parameterTypes = CanonicalResultType.Empty,
                branchTarget = inertProgramTarget,
                continuationTarget = inertProgramTarget,
            ).also(pool::add).resetInert(kind)
        }
        size++
        return block
    }

    fun pop(): BlockContext {
        val index = size - 1
        val block = pool[index]
        size = index
        return block
    }
}

internal enum class BlockKind {
    Function,
    Block,
    Loop,
    If,
    TryTable,
}

private val inertProgramTarget = ProgramTarget(0)

private fun checkElementIndex(index: Int, size: Int) {
    if (index !in 0 until size) throw IndexOutOfBoundsException("index: $index, size: $size")
}
