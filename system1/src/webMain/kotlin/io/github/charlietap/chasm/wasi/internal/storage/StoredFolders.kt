package io.github.charlietap.chasm.wasi.internal.storage

import io.github.charlietap.chasm.wasi.internal.JsPromise
import io.github.charlietap.chasm.wasi.internal.await
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock

internal val storedFolders = StoredFolders()

internal class StoredFolders {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val opening = Mutex()
    private val folders = HashMap<String, StoredFolder>()
    private val releasing = HashMap<String, JsPromise>()

    suspend fun acquire(
        name: String,
        now: Long,
    ): StoredFolder? {
        return opening.withLock {
            val folder = folders[name] ?: open(name, now)
            folder?.acquire()
            folder
        }
    }

    private suspend fun open(
        name: String,
        now: Long,
    ): StoredFolder? {

        val _ = releasing.remove(name)?.await()
        val lock = requestFolderLock(name).await()?.unsafeCast<FolderLock>() ?: return null

        try {

            val database = openFolderDatabase().await()!!.unsafeCast<FolderDatabase>()
            val folder = load(name, lock, database, now)
            folders[name] = folder

            return folder
        } catch (throwable: Throwable) {
            lock.release()
            releasing[name] = lock.released
            throw throwable
        }
    }

    private suspend fun load(
        name: String,
        lock: FolderLock,
        database: FolderDatabase,
        now: Long,
    ): StoredFolder {

        try {

            val records = readFolder(database, name).await()!!.unsafeCast<FolderRecords>()
            val tree = TreeBuilder(records, created = now).build()
            val folder = StoredFolder(
                tree = tree,
                writer = FolderWriter(database, name, tree),
                scope = scope,
                onUnused = {
                    val _ = folders.remove(name)
                    tree.storage = null
                    database.close()
                    lock.release()
                    releasing[name] = lock.released
                },
            )
            tree.storage = folder

            return folder
        } catch (throwable: Throwable) {
            database.close()
            throw throwable
        }
    }
}
