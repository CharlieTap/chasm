package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.wasi.internal.CallerMemory
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.GuestTrap
import io.github.charlietap.chasm.wasi.internal.ImportObject
import io.github.charlietap.chasm.wasi.internal.MemoryGuard
import io.github.charlietap.chasm.wasi.internal.exitFunction
import io.github.charlietap.chasm.wasi.internal.namedImports
import io.github.charlietap.chasm.wasi.internal.newImportObject
import io.github.charlietap.chasm.wasi.internal.register
import kotlin.js.JsAny

internal class Preview1Imports(
    private val session: Session,
    private val syscalls: Preview1Syscalls,
    private val failures: CallFailures,
    private val caller: CallerMemory,
    private val guard: MemoryGuard,
) {

    fun toFunctions(): ImportObject {

        val functions = newImportObject()
        registerProcess(functions)
        registerClocks(functions)
        registerDescriptors(functions)
        registerFiles(functions)
        registerPaths(functions)
        registerSockets(functions)

        return functions
    }

    private fun registerProcess(functions: ImportObject) {
        register(functions, guard, "args_get") { arrayPointer: Int, bufferPointer: Int ->
            syscall { syscalls.arguments.get(arrayPointer, bufferPointer) }
        }
        register(functions, guard, "args_sizes_get") { countPointer: Int, byteCountPointer: Int ->
            syscall { syscalls.arguments.sizes(countPointer, byteCountPointer) }
        }
        register(functions, guard, "environ_get") { arrayPointer: Int, bufferPointer: Int ->
            syscall { syscalls.environment.get(arrayPointer, bufferPointer) }
        }
        register(functions, guard, "environ_sizes_get") { countPointer: Int, byteCountPointer: Int ->
            syscall { syscalls.environment.sizes(countPointer, byteCountPointer) }
        }
        register(functions, "proc_exit", exitFunction(::recordExit))
        register(functions, guard, "proc_raise") { _: Int ->
            syscall { syscalls.process.raise() }
        }
        register(functions, guard, "random_get") { bufferPointer: Int, length: Int ->
            syscall { syscalls.random(bufferPointer, length) }
        }
        register(functions, guard, "sched_yield", ::yield)
    }

    private fun registerClocks(functions: ImportObject) {
        register(functions, guard, "clock_res_get") { id: Int, resultPointer: Int ->
            syscall { syscalls.clocks.resolution(id, resultPointer) }
        }
        register(functions, guard, "clock_time_get") { id: Int, _: Long, resultPointer: Int ->
            syscall { syscalls.clocks.time(id, resultPointer) }
        }
        register(functions, guard, "poll_oneoff") { subscriptionsPointer: Int, eventsPointer: Int, count: Int, resultPointer: Int ->
            syscall(Errno.NOTSUP) { syscalls.poll.poll(subscriptionsPointer, eventsPointer, count, resultPointer) }
        }
    }

    private fun registerDescriptors(functions: ImportObject) {
        register(functions, guard, "fd_close") { fd: Int ->
            syscall { syscalls.descriptors.close(fd) }
        }
        register(functions, guard, "fd_fdstat_get") { fd: Int, resultPointer: Int ->
            syscall { syscalls.descriptors.descriptorStat(fd, resultPointer) }
        }
        register(functions, guard, "fd_fdstat_set_flags") { fd: Int, flags: Int ->
            syscall { syscalls.descriptors.setFlags(fd, flags) }
        }
        register(functions, guard, "fd_fdstat_set_rights") { fd: Int, _: Long, _: Long ->
            syscall { syscalls.descriptors.setRights(fd) }
        }
        register(functions, guard, "fd_prestat_dir_name") { fd: Int, pathPointer: Int, length: Int ->
            syscall { syscalls.descriptors.preopenName(fd, pathPointer, length) }
        }
        register(functions, guard, "fd_prestat_get") { fd: Int, resultPointer: Int ->
            syscall { syscalls.descriptors.preopenStat(fd, resultPointer) }
        }
        register(functions, guard, "fd_read") { fd: Int, vectorsPointer: Int, vectorCount: Int, resultPointer: Int ->
            syscall(Errno.AGAIN) { syscalls.descriptors.read(fd, vectorsPointer, vectorCount, resultPointer) }
        }
        register(functions, guard, "fd_renumber") { from: Int, to: Int ->
            syscall { syscalls.descriptors.renumber(from, to) }
        }
        register(functions, guard, "fd_write") { fd: Int, vectorsPointer: Int, vectorCount: Int, resultPointer: Int ->
            syscall(Errno.AGAIN) { syscalls.descriptors.write(fd, vectorsPointer, vectorCount, resultPointer) }
        }
    }

    private fun registerFiles(functions: ImportObject) {
        register(functions, guard, "fd_advise") { fd: Int, offset: Long, length: Long, advice: Int ->
            syscall { syscalls.files.advise(fd, offset, length, advice) }
        }
        register(functions, guard, "fd_allocate") { fd: Int, _: Long, _: Long ->
            syscall { syscalls.files.allocate(fd) }
        }
        register(functions, guard, "fd_datasync") { fd: Int ->
            syscall { syscalls.files.syncData(fd) }
        }
        register(functions, guard, "fd_filestat_get") { fd: Int, resultPointer: Int ->
            syscall { syscalls.files.fileStat(fd, resultPointer) }
        }
        register(functions, guard, "fd_filestat_set_size") { fd: Int, size: Long ->
            syscall { syscalls.files.resize(fd, size) }
        }
        register(functions, guard, "fd_filestat_set_times") { fd: Int, accessTime: Long, modificationTime: Long, timestampFlags: Int ->
            syscall { syscalls.files.setTimes(fd, accessTime, modificationTime, timestampFlags) }
        }
        register(functions, guard, "fd_pread") { fd: Int, vectorsPointer: Int, vectorCount: Int, offset: Long, resultPointer: Int ->
            syscall { syscalls.files.readAt(fd, vectorsPointer, vectorCount, offset, resultPointer) }
        }
        register(functions, guard, "fd_pwrite") { fd: Int, vectorsPointer: Int, vectorCount: Int, offset: Long, resultPointer: Int ->
            syscall { syscalls.files.writeAt(fd, vectorsPointer, vectorCount, offset, resultPointer) }
        }
        register(functions, guard, "fd_readdir") { fd: Int, bufferPointer: Int, bufferLength: Int, cookie: Long, resultPointer: Int ->
            syscall { syscalls.files.readDirectory(fd, bufferPointer, bufferLength, cookie, resultPointer) }
        }
        register(functions, guard, "fd_seek") { fd: Int, offset: Long, origin: Int, resultPointer: Int ->
            syscall { syscalls.files.seek(fd, offset, origin, resultPointer) }
        }
        register(functions, guard, "fd_sync") { fd: Int ->
            syscall { syscalls.files.sync(fd) }
        }
        register(functions, guard, "fd_tell") { fd: Int, resultPointer: Int ->
            syscall { syscalls.files.tell(fd, resultPointer) }
        }
    }

    private fun registerPaths(functions: ImportObject) {
        register(functions, guard, "path_create_directory") { fd: Int, pathPointer: Int, pathLength: Int ->
            syscall { syscalls.paths.createDirectory(fd, pathPointer, pathLength) }
        }
        register(functions, guard, "path_filestat_get") {
            fd: Int,
            lookupFlags: Int,
            pathPointer: Int,
            pathLength: Int,
            resultPointer: Int,
            ->
            syscall { syscalls.paths.stat(fd, lookupFlags, pathPointer, pathLength, resultPointer) }
        }
        register(functions, guard, "path_filestat_set_times") {
            fd: Int,
            lookupFlags: Int,
            pathPointer: Int,
            pathLength: Int,
            accessTime: Long,
            modificationTime: Long,
            timestampFlags: Int,
            ->
            syscall { syscalls.paths.setTimes(fd, lookupFlags, pathPointer, pathLength, accessTime, modificationTime, timestampFlags) }
        }
        register(functions, guard, "path_link") {
            fd: Int,
            lookupFlags: Int,
            pathPointer: Int,
            pathLength: Int,
            targetFd: Int,
            targetPathPointer: Int,
            targetPathLength: Int,
            ->
            syscall { syscalls.paths.link(fd, lookupFlags, pathPointer, pathLength, targetFd, targetPathPointer, targetPathLength) }
        }
        register(functions, guard, "path_open") {
            fd: Int,
            lookupFlags: Int,
            pathPointer: Int,
            pathLength: Int,
            openFlags: Int,
            rights: Long,
            _: Long,
            descriptorFlags: Int,
            resultPointer: Int,
            ->
            syscall { syscalls.paths.open(fd, lookupFlags, pathPointer, pathLength, openFlags, rights, descriptorFlags, resultPointer) }
        }
        register(functions, guard, "path_readlink") {
            fd: Int,
            pathPointer: Int,
            pathLength: Int,
            bufferPointer: Int,
            bufferLength: Int,
            resultPointer: Int,
            ->
            syscall { syscalls.paths.readLink(fd, pathPointer, pathLength, bufferPointer, bufferLength, resultPointer) }
        }
        register(functions, guard, "path_remove_directory") { fd: Int, pathPointer: Int, pathLength: Int ->
            syscall { syscalls.paths.removeDirectory(fd, pathPointer, pathLength) }
        }
        register(functions, guard, "path_rename") {
            fd: Int,
            pathPointer: Int,
            pathLength: Int,
            targetFd: Int,
            targetPathPointer: Int,
            targetPathLength: Int,
            ->
            syscall { syscalls.paths.rename(fd, pathPointer, pathLength, targetFd, targetPathPointer, targetPathLength) }
        }
        register(functions, guard, "path_symlink") { targetPointer: Int, targetLength: Int, fd: Int, pathPointer: Int, pathLength: Int ->
            syscall { syscalls.paths.symlink(targetPointer, targetLength, fd, pathPointer, pathLength) }
        }
        register(functions, guard, "path_unlink_file") { fd: Int, pathPointer: Int, pathLength: Int ->
            syscall { syscalls.paths.unlink(fd, pathPointer, pathLength) }
        }
    }

    private fun registerSockets(functions: ImportObject) {
        register(functions, guard, "sock_accept") { fd: Int, _: Int, _: Int ->
            syscall { syscalls.sockets.refuse(fd) }
        }
        register(functions, guard, "sock_recv") { fd: Int, _: Int, _: Int, _: Int, _: Int, _: Int ->
            syscall { syscalls.sockets.refuse(fd) }
        }
        register(functions, guard, "sock_send") { fd: Int, _: Int, _: Int, _: Int, _: Int ->
            syscall { syscalls.sockets.refuse(fd) }
        }
        register(functions, guard, "sock_shutdown") { fd: Int, _: Int ->
            syscall { syscalls.sockets.refuse(fd) }
        }
    }

    private fun yield(): Int {
        return syscall { syscalls.process.yield() }
    }

    private fun recordExit(code: Int) {

        if (session.callInProgress) {
            return
        }

        try {
            val _ = syscall { syscalls.process.exit(code) }
        } catch (_: GuestTrap) {
            return
        }
    }

    private inline fun syscall(call: () -> Errno): Int {

        failures.noteNestedCall()
        session.beginCall(caller)

        try {
            return call().code
        } finally {
            session.endCall()
        }
    }

    private inline fun syscall(
        refusal: Errno,
        call: () -> Errno,
    ): Int {
        return syscall {
            try {
                call()
            } catch (_: WouldWait) {
                refusal
            }
        }
    }
}
