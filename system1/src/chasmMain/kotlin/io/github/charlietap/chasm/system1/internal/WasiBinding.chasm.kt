package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.embedding.error.InvocationError
import io.github.charlietap.chasm.embedding.function
import io.github.charlietap.chasm.embedding.interrupt
import io.github.charlietap.chasm.embedding.interruptible
import io.github.charlietap.chasm.embedding.shapes.ChasmResult
import io.github.charlietap.chasm.embedding.shapes.Import
import io.github.charlietap.chasm.embedding.shapes.Instance
import io.github.charlietap.chasm.embedding.shapes.Module
import io.github.charlietap.chasm.embedding.shapes.Store
import io.github.charlietap.chasm.embedding.shapes.map
import io.github.charlietap.chasm.embedding.value.ExecutionValue
import io.github.charlietap.chasm.host.ModuleIndex
import io.github.charlietap.chasm.runtime.type.ExternalType
import io.github.charlietap.chasm.system1.PlatformFileSystem
import io.github.charlietap.chasm.system1.PreopenError
import io.github.charlietap.chasm.system1.SyncError
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.system1.WasiResult
import io.github.charlietap.chasm.system1.internal.syscall.ClockSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.DescriptorSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.DirectoryEntryWriter
import io.github.charlietap.chasm.system1.internal.syscall.FileSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.PathSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.PollSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.ProcessSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.RandomSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.SocketSyscalls
import io.github.charlietap.chasm.system1.internal.syscall.StringArraySyscalls
import io.github.charlietap.chasm.system1.internal.syscall.Subscriptions
import io.github.charlietap.chasm.wasi.internal.path.MAX_LINK_EXPANSIONS
import io.github.charlietap.chasm.wasi.internal.path.PathResolver
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.coroutines.CoroutineContext

private const val PREVIEW1_MODULE = "wasi_snapshot_preview1"
private const val MEMORY_EXPORT = "memory"
private const val START_EXPORT = "_start"

internal actual suspend fun openBinding(config: WasiConfig): WasiResult<WasiBinding, PreopenError> {

    val table = DescriptorTable(MAX_DESCRIPTORS)
    val release = DescriptorRelease(table)
    val session = Session(release)
    val waiter = Waiter(session)

    insertStandardStreams(config, table)

    if (config.preopens.isNotEmpty()) {
        val error = releasingOnCancel(release) { openPreopens(config, table) }
        if (error != null) {
            release.release()
            return WasiResult.Error(error)
        }
    }

    val functions = Preview1Functions(
        session = session,
        arguments = StringArraySyscalls(session, config.arguments),
        environment = StringArraySyscalls(session, config.environment.map { (name, value) -> "$name=$value" }),
        clocks = ClockSyscalls(session, config.realtime, config.monotonic),
        descriptors = DescriptorSyscalls(session, table, waiter),
        files = FileSyscalls(session, table, DirectoryEntryWriter(session.memory)),
        paths = PathSyscalls(session, table, PathResolver(MAX_LINK_EXPANSIONS)),
        poll = PollSyscalls(session, table, waiter, Subscriptions(config.realtime, config.monotonic)),
        process = ProcessSyscalls(session),
        random = RandomSyscalls(session, config.random),
        sockets = SocketSyscalls(table),
    )

    return WasiResult.Success(WasiBinding(session, release, functions))
}

internal suspend fun <T> releasingOnCancel(
    release: DescriptorRelease,
    open: () -> T,
): T {
    try {
        return withContext(Dispatchers.IO) { open() }
    } catch (cancellation: CancellationException) {
        release.release()
        throw cancellation
    }
}

private fun openPreopens(
    config: WasiConfig,
    table: DescriptorTable,
): PreopenError? {

    guestPathError(config.preopens)?.let { error -> return error }

    val needsFullPath = config.fileSystem == PlatformFileSystem && needsFullHostPath()
    for (preopen in config.preopens) {
        val error = if (needsFullPath && !preopen.hostPath.startsWith('/')) {
            preopenError(preopen, "pass a full path on this platform, such as one inside the app's files directory")
        } else {
            insertPreopen(table, preopen, config.fileSystem.open(preopen, config.realtime))
        }
        if (error != null) {
            return error
        }
    }

    return null
}

internal actual class WasiBinding(
    private val session: Session,
    private val release: DescriptorRelease,
    private val functions: Preview1Functions,
) {

    actual val exitCode: Int?
        get() {
            return (session.termination as? Termination.Exit)?.code
        }

    fun imports(
        store: Store,
        module: Module,
    ): List<Import> {

        val memoryIndex = module.exports
            .firstOrNull { export -> export.name == MEMORY_EXPORT }
            ?.index as? ModuleIndex.MemoryIndex

        return module.imports.mapNotNull { definition ->

            val type = (definition.type as? ExternalType.Function)?.functionType
            if (definition.moduleName != PREVIEW1_MODULE || type == null) {
                return@mapNotNull null
            }

            functions.find(definition.entityName, type, memoryIndex)?.let { host ->
                Import(definition.moduleName, definition.entityName, function(store, type, host))
            }
        }
    }

    suspend fun start(
        store: Store,
        instance: Instance,
        context: CoroutineContext,
    ): ChasmResult<Int, InvocationError> {

        require(context[Job] == null) { "the context of start must not contain a Job" }
        check(!session.started) { "a Wasi runs one guest once" }
        session.started = true

        return try {
            withContext(context) { runGuest(store, instance) }
        } catch (exception: CancellationException) {
            session.markCancelled()
            throw exception
        }
    }

    actual suspend fun sync(): WasiResult<Unit, SyncError> {
        return WasiResult.Success(Unit)
    }

    actual fun close() {
        release.release()
    }

    private suspend fun CoroutineScope.runGuest(
        store: Store,
        instance: Instance,
    ): ChasmResult<Int, InvocationError> {

        val guest = coroutineContext.job
        guest.ensureActive()
        session.job = guest
        session.guestRunning = true

        val watcher = if (interruptible(store)) launchInterruptWatcher(store) else null
        val result = try {
            function(instance, START_EXPORT)()
        } finally {
            session.guestRunning = false
            session.job = null
            withContext(NonCancellable) {
                watcher?.cancelAndJoin()
            }
        }

        guest.ensureActive()

        return exitResult(result)
    }

    private fun CoroutineScope.launchInterruptWatcher(store: Store): Job {
        return launch(Dispatchers.Unconfined, CoroutineStart.UNDISPATCHED) {
            try {
                awaitCancellation()
            } finally {
                withContext(NonCancellable) {
                    while (session.guestRunning && !interrupt(store)) {
                        delay(1)
                    }
                }
            }
        }
    }

    private fun exitResult(
        result: ChasmResult<List<ExecutionValue>, InvocationError>,
    ): ChasmResult<Int, InvocationError> {
        return when (val termination = session.termination) {
            is Termination.Exit -> ChasmResult.Success(termination.code)
            Termination.Cancelled -> throw CancellationException("the guest's thread was interrupted")
            null -> result.map { _ -> 0 }
        }
    }
}
