package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.compiler.backend.abi.UNREACHABLE
import io.github.charlietap.chasm.compiler.backend.function.SiteRecorder

internal fun LowerContext.lowerUnreached() {
    if (kinds.atLeader() || position == chunk?.start) {
        trap(UNREACHABLE)
    }
}

internal fun LowerContext.lowerFunctionBody() {

    enterPrologue()
    lowerPrologue()

    lowerPositions(0, function.instructions.size)
    emit.place(bodyEnd)
    emit.enterSiteScope(SiteRecorder.NO_POSITION)
    returnUnreachable()

    lowerOutOfLine()
}

internal fun LowerContext.lowerPositions(
    start: Int,
    end: Int,
) {

    for (position in start until end) {

        counter?.enter(position, emit.codeUnits)
        emit.place(label(position))
        val reached = enterInstruction(position)
        emit.enterSiteScope(position)

        if (reached) {
            lowerInstruction(function.instructions[position], this)
        } else {
            lowerUnreached()
        }

        kinds.commit()
    }
    counter?.enter(end, emit.codeUnits)
}

internal fun LowerContext.lowerOutOfLine() {

    lowerExceptionHandling()

    outOfLine.forEach { path -> path() }
}
