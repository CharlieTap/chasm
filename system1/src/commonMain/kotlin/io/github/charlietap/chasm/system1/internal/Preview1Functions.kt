package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.host.HostFunction
import io.github.charlietap.chasm.host.HostParameters
import io.github.charlietap.chasm.host.HostStack
import io.github.charlietap.chasm.host.ModuleIndex
import io.github.charlietap.chasm.host.readI32
import io.github.charlietap.chasm.host.readI64
import io.github.charlietap.chasm.host.withMemory
import io.github.charlietap.chasm.host.writeI32
import io.github.charlietap.chasm.system1.internal.syscall.ClockSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.DescriptorSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.FileSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.PathSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.PollSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.ProcessSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.RandomSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.SocketSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.StringArraySyscalls
import io.github.charlietap.chasm.type.FunctionType
import io.github.charlietap.chasm.type.NumberType
import io.github.charlietap.chasm.type.ResultType
import io.github.charlietap.chasm.type.ValueType
import io.github.charlietap.chasm.wasi.internal.Errno

private val I32 = ValueType.Number(NumberType.I32)
private val I64 = ValueType.Number(NumberType.I64)

private val signatures = mapOf(
    "args_get" to syscallType(I32, I32),
    "args_sizes_get" to syscallType(I32, I32),
    "clock_res_get" to syscallType(I32, I32),
    "clock_time_get" to syscallType(I32, I64, I32),
    "environ_get" to syscallType(I32, I32),
    "environ_sizes_get" to syscallType(I32, I32),
    "fd_advise" to syscallType(I32, I64, I64, I32),
    "fd_allocate" to syscallType(I32, I64, I64),
    "fd_close" to syscallType(I32),
    "fd_datasync" to syscallType(I32),
    "fd_fdstat_get" to syscallType(I32, I32),
    "fd_fdstat_set_flags" to syscallType(I32, I32),
    "fd_fdstat_set_rights" to syscallType(I32, I64, I64),
    "fd_filestat_get" to syscallType(I32, I32),
    "fd_filestat_set_size" to syscallType(I32, I64),
    "fd_filestat_set_times" to syscallType(I32, I64, I64, I32),
    "fd_pread" to syscallType(I32, I32, I32, I64, I32),
    "fd_prestat_dir_name" to syscallType(I32, I32, I32),
    "fd_prestat_get" to syscallType(I32, I32),
    "fd_pwrite" to syscallType(I32, I32, I32, I64, I32),
    "fd_read" to syscallType(I32, I32, I32, I32),
    "fd_readdir" to syscallType(I32, I32, I32, I64, I32),
    "fd_renumber" to syscallType(I32, I32),
    "fd_seek" to syscallType(I32, I64, I32, I32),
    "fd_sync" to syscallType(I32),
    "fd_tell" to syscallType(I32, I32),
    "fd_write" to syscallType(I32, I32, I32, I32),
    "path_create_directory" to syscallType(I32, I32, I32),
    "path_filestat_get" to syscallType(I32, I32, I32, I32, I32),
    "path_filestat_set_times" to syscallType(I32, I32, I32, I32, I64, I64, I32),
    "path_link" to syscallType(I32, I32, I32, I32, I32, I32, I32),
    "path_open" to syscallType(I32, I32, I32, I32, I32, I64, I64, I32, I32),
    "path_readlink" to syscallType(I32, I32, I32, I32, I32, I32),
    "path_remove_directory" to syscallType(I32, I32, I32),
    "path_rename" to syscallType(I32, I32, I32, I32, I32, I32),
    "path_symlink" to syscallType(I32, I32, I32, I32, I32),
    "path_unlink_file" to syscallType(I32, I32, I32),
    "poll_oneoff" to syscallType(I32, I32, I32, I32),
    "proc_exit" to FunctionType(ResultType(listOf(I32)), ResultType(emptyList())),
    "proc_raise" to syscallType(I32),
    "random_get" to syscallType(I32, I32),
    "sched_yield" to syscallType(),
    "sock_accept" to syscallType(I32, I32, I32),
    "sock_recv" to syscallType(I32, I32, I32, I32, I32, I32),
    "sock_send" to syscallType(I32, I32, I32, I32, I32),
    "sock_shutdown" to syscallType(I32, I32),
)

private fun syscallType(vararg parameters: ValueType): FunctionType {
    return FunctionType(ResultType(parameters.toList()), ResultType(listOf(I32)))
}

internal class Preview1Functions(
    private val session: Session,
    private val arguments: StringArraySyscalls,
    private val environment: StringArraySyscalls,
    private val clocks: ClockSyscalls,
    private val descriptors: DescriptorSyscalls,
    private val files: FileSyscalls,
    private val paths: PathSyscalls,
    private val poll: PollSyscalls,
    private val process: ProcessSyscalls,
    private val random: RandomSyscalls,
    private val sockets: SocketSyscalls,
) {

    fun find(
        name: String,
        type: FunctionType,
        memoryIndex: ModuleIndex.MemoryIndex?,
    ): HostFunction? {

        if (signatures[name] != type) {
            return null
        }

        return when (name) {
            "args_get" -> syscall(memoryIndex) { parameters ->
                arguments.get(
                    arrayPointer = parameters.readI32(0),
                    bufferPointer = parameters.readI32(1),
                )
            }
            "args_sizes_get" -> syscall(memoryIndex) { parameters ->
                arguments.sizes(
                    countPointer = parameters.readI32(0),
                    byteCountPointer = parameters.readI32(1),
                )
            }
            "clock_res_get" -> syscall(memoryIndex) { parameters ->
                clocks.resolution(
                    id = parameters.readI32(0),
                    resultPointer = parameters.readI32(1),
                )
            }
            "clock_time_get" -> syscall(memoryIndex) { parameters ->
                clocks.time(
                    id = parameters.readI32(0),
                    resultPointer = parameters.readI32(2),
                )
            }
            "environ_get" -> syscall(memoryIndex) { parameters ->
                environment.get(
                    arrayPointer = parameters.readI32(0),
                    bufferPointer = parameters.readI32(1),
                )
            }
            "environ_sizes_get" -> syscall(memoryIndex) { parameters ->
                environment.sizes(
                    countPointer = parameters.readI32(0),
                    byteCountPointer = parameters.readI32(1),
                )
            }
            "fd_advise" -> syscall(memoryIndex) { parameters ->
                files.advise(
                    fd = parameters.readI32(0),
                    offset = parameters.readI64(1),
                    length = parameters.readI64(2),
                    advice = parameters.readI32(3),
                )
            }
            "fd_allocate" -> syscall(memoryIndex) { parameters ->
                files.allocate(parameters.readI32(0))
            }
            "fd_close" -> syscall(memoryIndex) { parameters ->
                descriptors.close(parameters.readI32(0))
            }
            "fd_datasync" -> syscall(memoryIndex) { parameters ->
                files.syncData(parameters.readI32(0))
            }
            "fd_fdstat_get" -> syscall(memoryIndex) { parameters ->
                descriptors.descriptorStat(
                    fd = parameters.readI32(0),
                    resultPointer = parameters.readI32(1),
                )
            }
            "fd_fdstat_set_flags" -> syscall(memoryIndex) { parameters ->
                descriptors.setFlags(
                    fd = parameters.readI32(0),
                    flags = parameters.readI32(1),
                )
            }
            "fd_fdstat_set_rights" -> syscall(memoryIndex) { parameters ->
                descriptors.setRights(parameters.readI32(0))
            }
            "fd_filestat_get" -> syscall(memoryIndex) { parameters ->
                files.fileStat(
                    fd = parameters.readI32(0),
                    resultPointer = parameters.readI32(1),
                )
            }
            "fd_filestat_set_size" -> syscall(memoryIndex) { parameters ->
                files.resize(
                    fd = parameters.readI32(0),
                    size = parameters.readI64(1),
                )
            }
            "fd_filestat_set_times" -> syscall(memoryIndex) { parameters ->
                files.setTimes(
                    fd = parameters.readI32(0),
                    accessTime = parameters.readI64(1),
                    modificationTime = parameters.readI64(2),
                    timestampFlags = parameters.readI32(3),
                )
            }
            "fd_pread" -> syscall(memoryIndex) { parameters ->
                files.readAt(
                    fd = parameters.readI32(0),
                    vectorsPointer = parameters.readI32(1),
                    vectorCount = parameters.readI32(2),
                    offset = parameters.readI64(3),
                    resultPointer = parameters.readI32(4),
                )
            }
            "fd_prestat_dir_name" -> syscall(memoryIndex) { parameters ->
                descriptors.preopenName(
                    fd = parameters.readI32(0),
                    pathPointer = parameters.readI32(1),
                    length = parameters.readI32(2),
                )
            }
            "fd_prestat_get" -> syscall(memoryIndex) { parameters ->
                descriptors.preopenStat(
                    fd = parameters.readI32(0),
                    resultPointer = parameters.readI32(1),
                )
            }
            "fd_pwrite" -> syscall(memoryIndex) { parameters ->
                files.writeAt(
                    fd = parameters.readI32(0),
                    vectorsPointer = parameters.readI32(1),
                    vectorCount = parameters.readI32(2),
                    offset = parameters.readI64(3),
                    resultPointer = parameters.readI32(4),
                )
            }
            "fd_read" -> syscall(memoryIndex) { parameters ->
                descriptors.read(
                    fd = parameters.readI32(0),
                    vectorsPointer = parameters.readI32(1),
                    vectorCount = parameters.readI32(2),
                    resultPointer = parameters.readI32(3),
                )
            }
            "fd_readdir" -> syscall(memoryIndex) { parameters ->
                files.readDirectory(
                    fd = parameters.readI32(0),
                    bufferPointer = parameters.readI32(1),
                    bufferLength = parameters.readI32(2),
                    cookie = parameters.readI64(3),
                    resultPointer = parameters.readI32(4),
                )
            }
            "fd_renumber" -> syscall(memoryIndex) { parameters ->
                descriptors.renumber(
                    from = parameters.readI32(0),
                    to = parameters.readI32(1),
                )
            }
            "fd_seek" -> syscall(memoryIndex) { parameters ->
                files.seek(
                    fd = parameters.readI32(0),
                    offset = parameters.readI64(1),
                    origin = parameters.readI32(2),
                    resultPointer = parameters.readI32(3),
                )
            }
            "fd_sync" -> syscall(memoryIndex) { parameters ->
                files.sync(parameters.readI32(0))
            }
            "fd_tell" -> syscall(memoryIndex) { parameters ->
                files.tell(
                    fd = parameters.readI32(0),
                    resultPointer = parameters.readI32(1),
                )
            }
            "fd_write" -> syscall(memoryIndex) { parameters ->
                descriptors.write(
                    fd = parameters.readI32(0),
                    vectorsPointer = parameters.readI32(1),
                    vectorCount = parameters.readI32(2),
                    resultPointer = parameters.readI32(3),
                )
            }
            "path_create_directory" -> syscall(memoryIndex) { parameters ->
                paths.createDirectory(
                    fd = parameters.readI32(0),
                    pathPointer = parameters.readI32(1),
                    pathLength = parameters.readI32(2),
                )
            }
            "path_filestat_get" -> syscall(memoryIndex) { parameters ->
                paths.stat(
                    fd = parameters.readI32(0),
                    lookupFlags = parameters.readI32(1),
                    pathPointer = parameters.readI32(2),
                    pathLength = parameters.readI32(3),
                    resultPointer = parameters.readI32(4),
                )
            }
            "path_filestat_set_times" -> syscall(memoryIndex) { parameters ->
                paths.setTimes(
                    fd = parameters.readI32(0),
                    lookupFlags = parameters.readI32(1),
                    pathPointer = parameters.readI32(2),
                    pathLength = parameters.readI32(3),
                    accessTime = parameters.readI64(4),
                    modificationTime = parameters.readI64(5),
                    timestampFlags = parameters.readI32(6),
                )
            }
            "path_link" -> syscall(memoryIndex) { parameters ->
                paths.link(
                    fd = parameters.readI32(0),
                    lookupFlags = parameters.readI32(1),
                    pathPointer = parameters.readI32(2),
                    pathLength = parameters.readI32(3),
                    targetFd = parameters.readI32(4),
                    targetPathPointer = parameters.readI32(5),
                    targetPathLength = parameters.readI32(6),
                )
            }
            "path_open" -> syscall(memoryIndex) { parameters ->
                paths.open(
                    fd = parameters.readI32(0),
                    lookupFlags = parameters.readI32(1),
                    pathPointer = parameters.readI32(2),
                    pathLength = parameters.readI32(3),
                    openFlags = parameters.readI32(4),
                    rights = parameters.readI64(5),
                    descriptorFlags = parameters.readI32(7),
                    resultPointer = parameters.readI32(8),
                )
            }
            "path_readlink" -> syscall(memoryIndex) { parameters ->
                paths.readLink(
                    fd = parameters.readI32(0),
                    pathPointer = parameters.readI32(1),
                    pathLength = parameters.readI32(2),
                    bufferPointer = parameters.readI32(3),
                    bufferLength = parameters.readI32(4),
                    resultPointer = parameters.readI32(5),
                )
            }
            "path_remove_directory" -> syscall(memoryIndex) { parameters ->
                paths.removeDirectory(
                    fd = parameters.readI32(0),
                    pathPointer = parameters.readI32(1),
                    pathLength = parameters.readI32(2),
                )
            }
            "path_rename" -> syscall(memoryIndex) { parameters ->
                paths.rename(
                    fd = parameters.readI32(0),
                    pathPointer = parameters.readI32(1),
                    pathLength = parameters.readI32(2),
                    targetFd = parameters.readI32(3),
                    targetPathPointer = parameters.readI32(4),
                    targetPathLength = parameters.readI32(5),
                )
            }
            "path_symlink" -> syscall(memoryIndex) { parameters ->
                paths.symlink(
                    targetPointer = parameters.readI32(0),
                    targetLength = parameters.readI32(1),
                    fd = parameters.readI32(2),
                    pathPointer = parameters.readI32(3),
                    pathLength = parameters.readI32(4),
                )
            }
            "path_unlink_file" -> syscall(memoryIndex) { parameters ->
                paths.unlink(
                    fd = parameters.readI32(0),
                    pathPointer = parameters.readI32(1),
                    pathLength = parameters.readI32(2),
                )
            }
            "poll_oneoff" -> syscall(memoryIndex) { parameters ->
                poll.poll(
                    subscriptionsPointer = parameters.readI32(0),
                    eventsPointer = parameters.readI32(1),
                    count = parameters.readI32(2),
                    resultPointer = parameters.readI32(3),
                )
            }
            "proc_exit" -> syscall(memoryIndex) { parameters ->
                process.exit(parameters.readI32(0))
            }
            "proc_raise" -> syscall(memoryIndex) { _ ->
                process.raise()
            }
            "random_get" -> syscall(memoryIndex) { parameters ->
                random.get(
                    bufferPointer = parameters.readI32(0),
                    length = parameters.readI32(1),
                )
            }
            "sched_yield" -> syscall(memoryIndex) { _ ->
                process.yield()
            }
            "sock_accept", "sock_recv", "sock_send", "sock_shutdown" -> syscall(memoryIndex) { parameters ->
                sockets.refuse(parameters.readI32(0))
            }
            else -> null
        }
    }

    private inline fun syscall(
        memoryIndex: ModuleIndex.MemoryIndex?,
        crossinline call: context(HostStack) (parameters: HostParameters) -> Errno,
    ): HostFunction {
        return HostFunction { parameters, results ->
            session.beginCall(memoryIndex?.let { index -> withMemory(index) { this } })
            try {
                results.writeI32(0, call(parameters).code)
            } finally {
                session.endCall()
            }
        }
    }
}
