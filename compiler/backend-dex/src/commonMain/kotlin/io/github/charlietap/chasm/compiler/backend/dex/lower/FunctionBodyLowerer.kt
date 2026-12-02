package io.github.charlietap.chasm.compiler.backend.dex.lower

import io.github.charlietap.chasm.compiler.backend.abi.UNREACHABLE

internal fun LowerContext.lowerUnreached() {
    if (kinds.atLeader()) {
        trap(UNREACHABLE)
    }
}

internal fun LowerContext.lowerFunctionBody() {

    enterPrologue()
    lowerPrologue()

    lowerPositions(0, function.instructions.size)
    emit.place(bodyEnd)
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
        if (worker.options.stacktraces) emit.line(line(position))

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
