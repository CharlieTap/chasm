package io.github.charlietap.chasm.wasi.internal

import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.wasi.internal.descriptor.ClosedInput
import io.github.charlietap.chasm.wasi.internal.descriptor.Descriptor
import io.github.charlietap.chasm.wasi.internal.descriptor.Directory
import io.github.charlietap.chasm.wasi.internal.descriptor.DiscardOutput
import io.github.charlietap.chasm.wasi.internal.descriptor.HostInput
import io.github.charlietap.chasm.wasi.internal.descriptor.HostOutput
import io.github.charlietap.chasm.wasi.internal.descriptor.NativeDirectory
import io.github.charlietap.chasm.wasi.internal.host.s1_open_root
import io.github.charlietap.chasm.wasi.internal.host.s1_open_stream

private const val STANDARD_INPUT = 0
private const val STANDARD_OUTPUT = 1
private const val STANDARD_ERROR = 2

internal actual fun openPreopen(preopen: PreopenDirectory): Outcome<Directory> {
    return outcomeOf(s1_open_root(preopen.hostPath)) { opened -> NativeDirectory(opened.toInt()) }
}

internal actual fun standardInput(): Descriptor {
    val opened = s1_open_stream(STANDARD_INPUT)
    return if (opened < 0) ClosedInput() else HostInput(opened.toInt())
}

internal actual fun standardOutput(): Descriptor {
    return hostOutput(STANDARD_OUTPUT)
}

internal actual fun standardError(): Descriptor {
    return hostOutput(STANDARD_ERROR)
}

private fun hostOutput(number: Int): Descriptor {
    val opened = s1_open_stream(number)
    return if (opened < 0) DiscardOutput() else HostOutput(opened.toInt())
}
