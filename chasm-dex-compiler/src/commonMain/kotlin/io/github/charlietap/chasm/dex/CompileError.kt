package io.github.charlietap.chasm.dex

abstract class CompileError private constructor(
    val message: String,
) {

    override fun toString(): String {
        return message
    }

    class InvalidConfiguration internal constructor(
        message: String,
    ) : CompileError(message)

    class LimitExceeded internal constructor(
        message: String,
    ) : CompileError(message)

    class Unreadable internal constructor(
        message: String,
    ) : CompileError(message)

    class Malformed internal constructor(
        message: String,
    ) : CompileError(message)

    class Invalid internal constructor(
        message: String,
    ) : CompileError(message)

    class Unsupported internal constructor(
        message: String,
        val functionIndices: Set<Int>,
    ) : CompileError(message)

    class GenerationFailed internal constructor(
        message: String,
        val functionIndices: Set<Int>,
    ) : CompileError(message)

    class OutputFailed internal constructor(
        message: String,
    ) : CompileError(message)
}
