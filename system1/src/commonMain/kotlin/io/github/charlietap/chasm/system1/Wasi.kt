package io.github.charlietap.chasm.system1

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
import io.github.charlietap.chasm.system1.internal.DescriptorEntry
import io.github.charlietap.chasm.system1.internal.DescriptorRelease
import io.github.charlietap.chasm.system1.internal.DescriptorTable
import io.github.charlietap.chasm.system1.internal.Preview1Functions
import io.github.charlietap.chasm.system1.internal.Session
import io.github.charlietap.chasm.system1.internal.Termination
import io.github.charlietap.chasm.system1.internal.Waiter
import io.github.charlietap.chasm.system1.internal.inputEntry
import io.github.charlietap.chasm.system1.internal.outputEntry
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
import io.github.charlietap.chasm.wasi.WasiError
import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.openPreopen
import io.github.charlietap.chasm.wasi.internal.path.PathResolver
import io.github.charlietap.chasm.wasi.internal.standardError
import io.github.charlietap.chasm.wasi.internal.standardOutput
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
private const val MAX_DESCRIPTORS = 65536
private const val MAX_LINK_EXPANSIONS = 40

public fun wasi(
    store: Store,
    config: WasiConfig = WasiConfig(),
): ChasmResult<Wasi, WasiError> {

    val table = DescriptorTable(MAX_DESCRIPTORS)
    val release = DescriptorRelease(table)
    val session = Session(release)
    val waiter = Waiter(session)

    val _ = table.insert(inputEntry(config.stdin, table))
    val _ = table.insert(outputEntry(config.stdout, table) { standardOutput() })
    val _ = table.insert(outputEntry(config.stderr, table) { standardError() })

    for (preopen in config.preopens) {
        when (val opened = openPreopen(preopen)) {
            is Value -> {
                val entry = DescriptorEntry(
                    descriptor = opened.value,
                    canRead = true,
                    canWrite = !preopen.readOnly,
                    readOnly = preopen.readOnly,
                    guestPath = preopen.guestPath.encodeToByteArray(),
                )
                val _ = table.insert(entry)
            }
            is Errno -> {
                release.release()
                val message = "cannot open ${preopen.hostPath}: ${opened.name.lowercase()}"
                return ChasmResult.Error(WasiError.PreopenUnavailable(preopen, message))
            }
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

    return ChasmResult.Success(Wasi(store, session, release, functions, interruptible(store)))
}

public class Wasi internal constructor(
    private val store: Store,
    private val session: Session,
    private val release: DescriptorRelease,
    private val functions: Preview1Functions,
    private val interruptible: Boolean,
) : AutoCloseable {

    public val exitCode: Int?
        get() {
            return (session.termination as? Termination.Exit)?.code
        }

    public fun imports(module: Module): List<Import> {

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

    public suspend fun start(
        instance: Instance,
        context: CoroutineContext = Dispatchers.IO,
    ): ChasmResult<Int, InvocationError> {

        require(context[Job] == null) { "the context of start must not contain a Job" }
        check(!session.started) { "a Wasi runs one guest once" }
        session.started = true

        return try {
            withContext(context) { runGuest(instance) }
        } catch (exception: CancellationException) {
            session.markCancelled()
            throw exception
        }
    }

    override fun close() {
        release.release()
    }

    private suspend fun CoroutineScope.runGuest(instance: Instance): ChasmResult<Int, InvocationError> {

        val guest = coroutineContext.job
        guest.ensureActive()
        session.job = guest
        session.guestRunning = true

        val watcher = if (interruptible) launchInterruptWatcher() else null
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

    private fun CoroutineScope.launchInterruptWatcher(): Job {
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
