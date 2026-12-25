package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.wasi.internal.CallerMemory
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.ImportObject
import io.github.charlietap.chasm.wasi.internal.MemoryGuard
import io.github.charlietap.chasm.wasi.internal.WaitFlag
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryDirectory
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryFile
import io.github.charlietap.chasm.wasi.internal.fourArgumentWaitSwitch
import io.github.charlietap.chasm.wasi.internal.oneArgumentWaitSwitch
import io.github.charlietap.chasm.wasi.internal.registerWaitSwitch
import io.github.charlietap.chasm.wasi.internal.storage.StoredFolder
import kotlin.js.JsAny
import kotlin.time.TimeSource

private const val WAIT = -1

private val fourArguments = fourArgumentWaitSwitch()
private val oneArgument = oneArgumentWaitSwitch()

internal class SuspendingImports(
    private val session: Session,
    private val table: DescriptorTable,
    private val syscalls: Preview1Syscalls,
    private val failures: CallFailures,
    private val suspension: GuestSuspension,
    private val caller: CallerMemory,
    private val guard: MemoryGuard,
    private val mayWait: WaitFlag,
) {

    private var pollStarted = TimeSource.Monotonic.markNow()

    fun replaceIn(functions: ImportObject) {
        registerStreams(functions)
        registerPoll(functions)
        registerSyncs(functions)
    }

    private fun registerStreams(functions: ImportObject) {

        val read = { fd: Int, vectorsPointer: Int, vectorCount: Int, resultPointer: Int, _: Boolean ->
            syscall { syscalls.descriptors.read(fd, vectorsPointer, vectorCount, resultPointer) }
        }
        val write = { fd: Int, vectorsPointer: Int, vectorCount: Int, resultPointer: Int, _: Boolean ->
            syscall { syscalls.descriptors.write(fd, vectorsPointer, vectorCount, resultPointer) }
        }

        register(functions, "fd_read", fourArguments, read)
        register(functions, "fd_write", fourArguments, write)
    }

    private fun registerPoll(functions: ImportObject) {

        val poll = { subscriptionsPointer: Int, eventsPointer: Int, count: Int, resultPointer: Int, resumed: Boolean ->
            if (!resumed) {
                pollStarted = TimeSource.Monotonic.markNow()
            }
            syscall {
                syscalls.poll.pollFrom(subscriptionsPointer, eventsPointer, count, resultPointer, pollStarted, resumed)
            }
        }

        register(functions, "poll_oneoff", fourArguments, poll)
    }

    private fun registerSyncs(functions: ImportObject) {

        val sync = { fd: Int, _: Int, _: Int, _: Int, resumed: Boolean ->
            syscall {
                val saved = syscalls.files.sync(fd)
                awaitSave(fd, resumed)
                saved
            }
        }
        val syncData = { fd: Int, _: Int, _: Int, _: Int, resumed: Boolean ->
            syscall {
                val saved = syscalls.files.syncData(fd)
                awaitSave(fd, resumed)
                saved
            }
        }

        register(functions, "fd_sync", oneArgument, sync)
        register(functions, "fd_datasync", oneArgument, syncData)
    }

    private fun register(
        functions: ImportObject,
        name: String,
        waitSwitch: JsAny,
        call: (Int, Int, Int, Int, Boolean) -> Int,
    ) {
        registerWaitSwitch(functions, guard, mayWait, name, waitSwitch, call, suspension::startWaiting, suspension::resume)
    }

    private fun awaitSave(
        fd: Int,
        resumed: Boolean,
    ) {
        val folder = storedFolder(fd)
        if (!resumed && folder?.isSaving == true) {
            throw WouldWait { val _ = folder.awaitSaved() }
        }
    }

    private fun storedFolder(fd: Int): StoredFolder? {

        val tree = when (val descriptor = table[fd]?.descriptor) {
            is MemoryFile -> descriptor.tree
            is MemoryDirectory -> descriptor.tree
            else -> null
        }

        return tree?.storage as? StoredFolder
    }

    private inline fun syscall(call: () -> Errno): Int {

        failures.noteNestedCall()
        session.beginCall(caller)

        try {
            return call().code
        } catch (wait: WouldWait) {
            suspension.begin(wait.awaitChange)
            return WAIT
        } finally {
            if (!suspension.isActive) {
                session.endCall()
            }
        }
    }
}
