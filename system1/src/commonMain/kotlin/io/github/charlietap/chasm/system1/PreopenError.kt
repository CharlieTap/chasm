package io.github.charlietap.chasm.system1

public abstract class PreopenError private constructor(
    public val preopen: PreopenDirectory,
    public val message: String,
) {

    override fun toString(): String {
        return message
    }

    public class Unavailable internal constructor(
        preopen: PreopenDirectory,
        message: String,
    ) : PreopenError(preopen, message)

    public class InUse internal constructor(
        preopen: PreopenDirectory,
        message: String,
    ) : PreopenError(preopen, message)
}
