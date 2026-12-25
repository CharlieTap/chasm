package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.system1.PlatformFileSystem
import io.github.charlietap.chasm.system1.PreopenDirectory
import io.github.charlietap.chasm.system1.PreopenError
import io.github.charlietap.chasm.system1.SyncError
import io.github.charlietap.chasm.system1.WasiClock
import io.github.charlietap.chasm.system1.WasiConfig
import io.github.charlietap.chasm.wasi.internal.Value
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryDirectory
import io.github.charlietap.chasm.wasi.internal.path.pathParts
import io.github.charlietap.chasm.wasi.internal.storage.StorageException
import io.github.charlietap.chasm.wasi.internal.storage.StoredFolder
import io.github.charlietap.chasm.wasi.internal.storage.StoredFolders
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

internal class Folders(
    private val table: DescriptorTable,
    private val release: DescriptorRelease,
    private val clock: WasiClock,
    private val storedFolders: StoredFolders,
) {

    private val stored = ArrayList<StoredPreopen>()

    suspend fun open(config: WasiConfig): PreopenError? {

        try {

            val error = guestPathError(config.preopens) ?: withContext(NonCancellable) { openAll(config) }
            currentCoroutineContext().ensureActive()
            if (error != null) {
                close()
            }

            return error
        } catch (throwable: Throwable) {
            close()
            throw throwable
        }
    }

    suspend fun sync(): SyncError? {

        var error: SyncError? = null
        for (preopen in stored) {
            val exception = preopen.folder.awaitSaved()
            if (exception != null && error == null) {
                error = syncError(preopen.directory, exception)
            }
        }

        return error
    }

    fun close() {

        release.release()
        for (preopen in stored) {
            preopen.folder.release()
        }

        stored.clear()
    }

    private suspend fun openAll(config: WasiConfig): PreopenError? {

        for (preopen in config.preopens) {
            val error = if (config.fileSystem == PlatformFileSystem) {
                openStored(preopen)
            } else {
                insertPreopen(table, preopen, config.fileSystem.open(preopen, clock))
            }
            if (error != null) {
                return error
            }
        }

        return null
    }

    private suspend fun openStored(preopen: PreopenDirectory): PreopenError? {

        val parts = pathParts(preopen.hostPath)
        if (parts.isEmpty()) {
            return preopenError(preopen, "the folder needs a name")
        }
        if (".." in parts) {
            return preopenError(preopen, "hostPath has a .. part")
        }

        val folder = try {
            storedFolders.acquire(parts.joinToString("/"), clock.nanoseconds())
        } catch (exception: StorageException) {
            return preopenError(preopen, exception.message)
        }
        if (folder == null) {
            val message = "cannot open ${preopen.hostPath}: another tab or worker holds it"
            return PreopenError.InUse(preopen, message)
        }

        stored += StoredPreopen(preopen, folder)

        return insertPreopen(table, preopen, Value(MemoryDirectory(folder.tree, folder.tree.root, clock)))
    }

    private fun syncError(
        preopen: PreopenDirectory,
        exception: StorageException,
    ): SyncError {

        val message = "cannot save ${preopen.hostPath}: ${exception.message}"

        return if (exception.isOutOfSpace) SyncError.OutOfSpace(preopen, message) else SyncError.Failed(preopen, message)
    }

    private class StoredPreopen(
        val directory: PreopenDirectory,
        val folder: StoredFolder,
    )
}
