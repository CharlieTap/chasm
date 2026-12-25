package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.system1.internal.syscall.ClockSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.DescriptorSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.FileSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.PathSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.PollSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.ProcessSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.SocketSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.StringArraySyscalls
import io.github.charlietap.chasm.wasi.internal.Errno

internal class Preview1Syscalls(
    val arguments: StringArraySyscalls,
    val environment: StringArraySyscalls,
    val clocks: ClockSyscalls,
    val descriptors: DescriptorSyscalls,
    val files: FileSyscalls,
    val paths: PathSyscalls,
    val poll: PollSyscalls,
    val process: ProcessSyscalls,
    val random: (bufferPointer: Int, length: Int) -> Errno,
    val sockets: SocketSyscalls,
)
