package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.system1.PreopenError
import io.github.charlietap.chasm.system1.StartError
import io.github.charlietap.chasm.system1.SyncError
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.WasiResult
import io.github.charlietap.chasm.system1.internal.syscall.ClockSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.DescriptorSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.DirectoryEntryWriter
import io.github.charlietap.chasm.system1.internal.syscall.EntropySyscalls
import io.github.charlietap.chasm.system1.internal.syscall.FileSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.PathSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.PollSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.ProcessSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.RandomSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.SocketSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.StringArraySyscalls
import io.github.charlietap.chasm.system1.internal.syscall.Subscriptions
import io.github.charlietap.chasm.wasi.internal.CallerMemory
import io.github.charlietap.chasm.wasi.internal.MemoryRefresher
import io.github.charlietap.chasm.wasi.internal.SystemRandom
import io.github.charlietap.chasm.wasi.internal.WaitFlag
import io.github.charlietap.chasm.wasi.internal.await
import io.github.charlietap.chasm.wasi.internal.browserCanWait
import io.github.charlietap.chasm.wasi.internal.namedImports
import io.github.charlietap.chasm.wasi.internal.newMemoryGuard
import io.github.charlietap.chasm.wasi.internal.newWaitFlag
import io.github.charlietap.chasm.wasi.internal.path.MAX_LINK_EXPANSIONS
import io.github.charlietap.chasm.wasi.internal.path.PathResolver
import io.github.charlietap.chasm.wasi.internal.storage.storedFolders
import io.github.charlietap.chasm.wasi.internal.trapFunction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlin.js.JsAny

private val trap = trapFunction()

internal actual suspend fun openBinding(config: WasiConfig): WasiResult<WasiBinding, PreopenError> {

    val table = DescriptorTable(MAX_DESCRIPTORS)
    val release = DescriptorRelease(table)
    val session = Session(release)
    val waiter = Waiter(session)
    val realtime = refreshing(config.realtime, session)
    val monotonic = refreshing(config.monotonic, session)

    insertStandardStreams(config, table)

    val folders = Folders(table, release, realtime, storedFolders)
    val error = folders.open(config)
    if (error != null) {
        return WasiResult.Error(error)
    }

    val random = when (config.random) {
        is SystemRandom -> EntropySyscalls(session)::get
        else -> RandomSyscalls(session, RefreshingRandom(config.random, session))::get
    }
    val syscalls = Preview1Syscalls(
        arguments = StringArraySyscalls(session, config.arguments),
        environment = StringArraySyscalls(session, config.environment.map { (name, value) -> "$name=$value" }),
        clocks = ClockSyscalls(session, realtime, monotonic),
        descriptors = DescriptorSyscalls(session, table, waiter),
        files = FileSyscalls(session, table, DirectoryEntryWriter(session.memory)),
        paths = PathSyscalls(session, table, PathResolver(MAX_LINK_EXPANSIONS)),
        poll = PollSyscalls(session, table, waiter, Subscriptions(realtime, monotonic)),
        process = ProcessSyscalls(session),
        random = random,
        sockets = SocketSyscalls(table),
    )

    val failures = CallFailures(session)

    return WasiResult.Success(
        WasiBinding(
            session = session,
            table = table,
            folders = folders,
            syscalls = syscalls,
            failures = failures,
            suspension = GuestSuspension(session, failures),
            canWait = browserCanWait(),
            mayWait = newWaitFlag(),
        ),
    )
}

internal actual class WasiBinding(
    private val session: Session,
    private val table: DescriptorTable,
    private val folders: Folders,
    private val syscalls: Preview1Syscalls,
    private val failures: CallFailures,
    private val suspension: GuestSuspension,
    private val canWait: Boolean,
    private val mayWait: WaitFlag,
) {

    actual val exitCode: Int?
        get() {
            return (session.termination as? Termination.Exit)?.code
        }

    fun imports(instance: () -> JsAny): JsAny {

        val caller = CallerMemory()
        val guard = newMemoryGuard(instance, MemoryRefresher(caller)::refresh, failures::record, trap)
        caller.guard = guard

        val functions = Preview1Imports(session, syscalls, failures, caller, guard).toFunctions()
        if (canWait) {
            SuspendingImports(session, table, syscalls, failures, suspension, caller, guard, mayWait).replaceIn(functions)
        }

        return namedImports(functions)
    }

    suspend fun start(instance: JsAny): WasiResult<Int, StartError> {

        val context = currentCoroutineContext()
        val job = context[Job]
        job?.ensureActive()

        if (!exportsStart(instance)) {
            return WasiResult.Error(StartError.MissingStart("the module exports no _start function"))
        }

        check(!session.started) { "a Wasi runs one guest once" }
        session.started = true
        session.job = job
        failures.forget()

        val failure = if (canWait) {
            runWaiting(instance, CoroutineScope(context))
        } else {
            runStart(instance)
        }
        session.job = null
        if (job?.isActive == false) {
            session.markCancelled()
            throw CancellationException("the guest was cancelled")
        }

        return exitResult(failure)
    }

    actual suspend fun sync(): WasiResult<Unit, SyncError> {
        val error = folders.sync()
        return if (error == null) WasiResult.Success(Unit) else WasiResult.Error(error)
    }

    actual fun close() {
        suspension.cancel()
        folders.close()
    }

    private suspend fun runWaiting(
        instance: JsAny,
        scope: CoroutineScope,
    ): JsAny? {

        suspension.enterRun(scope)

        return withContext(NonCancellable) { runWaitingStart(instance, mayWait, suspension::leaveRun).await() }
    }

    private suspend fun exitResult(failure: JsAny?): WasiResult<Int, StartError> {
        return when (val termination = session.termination) {
            is Termination.Exit -> syncedResult(termination.code)
            Termination.Cancelled -> throw CancellationException("the guest was cancelled")
            null -> {
                if (failure == null) {
                    syncedResult(0)
                } else {
                    WasiResult.Error(trapped(failure))
                }
            }
        }
    }

    private suspend fun syncedResult(exitCode: Int): WasiResult<Int, StartError> {
        return when (val error = folders.sync()) {
            null -> WasiResult.Success(exitCode)
            else -> WasiResult.Error(StartError.SyncFailed(error))
        }
    }

    private fun trapped(failure: JsAny): StartError {
        return StartError.Trapped("the guest trapped: ${describe(failures.first ?: failure)}")
    }
}
