package io.github.charlietap.chasm.compiled

abstract class CompiledModuleError private constructor(
    val message: String,
) {

    override fun toString(): String {
        return message
    }

    class Unreadable internal constructor(
        message: String,
    ) : CompiledModuleError(message)

    class Malformed internal constructor(
        message: String,
    ) : CompiledModuleError(message)

    class Incompatible internal constructor(
        message: String,
    ) : CompiledModuleError(message)
}
