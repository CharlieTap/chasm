package io.github.charlietap.chasm.system1

public abstract class StartError private constructor(
    public val message: String,
) {

    override fun toString(): String {
        return message
    }

    public class Trapped internal constructor(message: String) : StartError(message)

    public class SyncFailed internal constructor(
        public val error: SyncError,
    ) : StartError(error.message)

    public class MissingStart internal constructor(message: String) : StartError(message)
}
