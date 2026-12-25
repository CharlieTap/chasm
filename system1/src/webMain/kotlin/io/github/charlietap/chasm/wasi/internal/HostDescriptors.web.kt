package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.wasi.internal.descriptor.ClosedInput
import io.github.charlietap.chasm.wasi.internal.descriptor.ConsoleOutput
import io.github.charlietap.chasm.wasi.internal.descriptor.Descriptor
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory

internal actual fun openPreopen(preopen: PreopenDirectory): Outcome<Directory> {
    return Errno.NOTSUP
}

internal actual fun standardInput(): Descriptor {
    return ClosedInput()
}

internal actual fun standardOutput(): Descriptor {
    return ConsoleOutput(::consoleLog)
}

internal actual fun standardError(): Descriptor {
    return ConsoleOutput(::consoleError)
}
