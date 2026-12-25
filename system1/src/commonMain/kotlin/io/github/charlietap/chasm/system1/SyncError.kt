package io.github.charlietap.chasm.system1

public abstract class SyncError private constructor(
    public val preopen: PreopenDirectory,
    public val message: String,
) {

    override fun toString(): String {
        return message
    }

    public class OutOfSpace internal constructor(
        preopen: PreopenDirectory,
        message: String,
    ) : SyncError(preopen, message)

    public class Failed internal constructor(
        preopen: PreopenDirectory,
        message: String,
    ) : SyncError(preopen, message)
}
