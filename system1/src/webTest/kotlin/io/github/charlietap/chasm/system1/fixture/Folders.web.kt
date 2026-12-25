package io.github.charlietap.chasm.system1.fixture

import io.github.charlietap.chasm.wasi.internal.JsPromise
import io.github.charlietap.chasm.wasi.internal.await
import io.github.charlietap.chasm.wasi.internal.storage.FolderDatabase
import io.github.charlietap.chasm.wasi.internal.storage.openFolderDatabase
import kotlin.js.JsAny
import kotlin.js.js
import kotlin.js.unsafeCast

private const val PATH_POINTER = 64
private const val DESCRIPTOR_POINTER = 72
private const val VECTOR_POINTER = 80
private const val COUNT_POINTER = 88
private const val WORD_POINTER = 96

internal fun writeSavedWord(
    imports: JsAny,
    instance: JsAny,
    word: Int,
): Int {

    val descriptor = openSavedWord(imports, instance)
    writeMemoryWord(instance, WORD_POINTER, word)

    return callImport(imports, "fd_write", descriptor, VECTOR_POINTER, 1, COUNT_POINTER)
}

internal fun readSavedWord(
    imports: JsAny,
    instance: JsAny,
): Int {

    val descriptor = openSavedWord(imports, instance)
    writeMemoryWord(instance, WORD_POINTER, 0)
    val _ = callImport(imports, "fd_read", descriptor, VECTOR_POINTER, 1, COUNT_POINTER)

    return memoryWord(instance, WORD_POINTER)
}

internal fun openSavedWord(
    imports: JsAny,
    instance: JsAny,
): Int {

    writeMemoryWord(instance, PATH_POINTER, 'f'.code)
    writeMemoryWord(instance, VECTOR_POINTER, WORD_POINTER)
    writeMemoryWord(instance, VECTOR_POINTER + Int.SIZE_BYTES, Int.SIZE_BYTES)
    val _ = createFile(imports, PATH_POINTER, 1, DESCRIPTOR_POINTER)

    return memoryWord(instance, DESCRIPTOR_POINTER)
}

internal fun refuseSaves(errorName: String): Unit = js(
    """{
    var prototype = IDBObjectStore.prototype;
    prototype.allowedPut = prototype.allowedPut || prototype.put;
    prototype.put = function () {
        throw new DOMException('refused by the test', errorName);
    };
}""",
)

internal fun allowSaves(): Unit = js("{ IDBObjectStore.prototype.put = IDBObjectStore.prototype.allowedPut; }")

internal fun folderGivenBack(folder: String): JsPromise = js("navigator.locks.request('system1:' + folder, function () { return null; })")

internal suspend fun storeDamagedFolder(folder: String) {
    val database = openFolderDatabase().await()!!.unsafeCast<FolderDatabase>()
    val _ = putDamagedEntry(database, folder).await()
    database.close()
}

private fun putDamagedEntry(
    database: FolderDatabase,
    folder: String,
): JsPromise = js(
    """new Promise(function (resolve) {
    var transaction = database.transaction('entries', 'readwrite');
    var entry = {
        path: 'missing/link', type: 7, inode: 2, target: 'f', accessTime: '0', modificationTime: '0', changeTime: '0'
    };
    transaction.objectStore('entries').put(entry, [folder, entry.path]);
    transaction.oncomplete = function () {
        resolve(null);
    };
})""",
)
