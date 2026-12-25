package io.github.charlietap.chasm.wasi.internal.storage

import io.github.charlietap.chasm.wasi.internal.Errno
import io.github.charlietap.chasm.wasi.internal.descriptor.MemoryTree
import io.github.charlietap.chasm.wasi.internal.descriptor.TreeStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

internal class StoredFolder(
    val tree: MemoryTree,
    private val writer: FolderWriter,
    private val scope: CoroutineScope,
    private val onUnused: () -> Unit,
) : TreeStorage {

    val isSaving: Boolean
        get() {
            return saving != null
        }

    private var users = 0
    private var unsaved = false
    private var saving: Job? = null
    private var failure: StorageException? = null

    override fun markChanged() {
        unsaved = true
        if (saving == null) {
            val _ = startSaving()
        }
    }

    override fun sync(): Errno {

        val lastFailure = failure
        if (unsaved && saving == null) {
            val _ = startSaving()
        }

        return when {
            lastFailure == null -> Errno.SUCCESS
            lastFailure.isOutOfSpace -> Errno.NOSPC
            else -> Errno.IO
        }
    }

    suspend fun awaitSaved(): StorageException? {

        while (unsaved || saving != null) {
            (saving ?: startSaving()).join()
            failure?.let { exception -> return exception }
        }

        return null
    }

    fun acquire() {
        users++
    }

    fun release() {

        users--
        if (users > 0 || saving != null) {
            return
        }

        if (unsaved) {
            val _ = startSaving()
        } else {
            onUnused()
        }
    }

    private fun startSaving(): Job {

        val job = scope.launch {
            save()
            saving = null
            if (users == 0) {
                onUnused()
            }
        }
        saving = job

        return job
    }

    private suspend fun save() {
        do {
            unsaved = false
            try {
                writer.write()
                failure = null
            } catch (exception: StorageException) {
                unsaved = true
                failure = exception
            }
        } while (unsaved && failure == null)
    }
}
