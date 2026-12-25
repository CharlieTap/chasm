package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.WasiInput
import io.github.charlietap.chasm.system1.WasiOutput
import io.github.charlietap.chasm.wasi.internal.descriptor.ClosedInput
import io.github.charlietap.chasm.wasi.internal.descriptor.Descriptor
import io.github.charlietap.chasm.wasi.internal.descriptor.DiscardOutput
import io.github.charlietap.chasm.wasi.internal.descriptor.PipeReader
import io.github.charlietap.chasm.wasi.internal.descriptor.PipeWriter
import io.github.charlietap.chasm.wasi.internal.standardError
import io.github.charlietap.chasm.wasi.internal.standardInput
import io.github.charlietap.chasm.wasi.internal.standardOutput

internal fun insertStandardStreams(
    config: WasiConfig,
    table: DescriptorTable,
) {
    val _ = table.insert(inputEntry(config.stdin, table))
    val _ = table.insert(outputEntry(config.stdout, table) { standardOutput() })
    val _ = table.insert(outputEntry(config.stderr, table) { standardError() })
}

internal fun inputEntry(
    input: WasiInput,
    owner: Any,
): DescriptorEntry {

    val descriptor = when (input) {
        WasiInput.Closed -> ClosedInput()
        WasiInput.Inherited -> standardInput()
        is WasiInput.Pipe -> {
            input.pipe.attachGuestReader(owner)
            PipeReader(input.pipe)
        }
    }

    return DescriptorEntry(descriptor, canRead = true, canWrite = false)
}

internal inline fun outputEntry(
    output: WasiOutput,
    owner: Any,
    inherited: () -> Descriptor,
): DescriptorEntry {

    val descriptor = when (output) {
        WasiOutput.Discard -> DiscardOutput()
        WasiOutput.Inherited -> inherited()
        is WasiOutput.Pipe -> {
            output.pipe.attachGuestWriter(owner)
            PipeWriter(output.pipe)
        }
    }

    return DescriptorEntry(descriptor, canRead = false, canWrite = true)
}
