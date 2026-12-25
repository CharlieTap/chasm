package io.github.charlietap.chasm.wasi.internal.storage

import io.github.charlietap.chasm.wasi.internal.JsPromise
import kotlin.js.JsAny
import kotlin.js.js

internal external interface FolderDatabase : JsAny {

    fun close()
}

internal fun openFolderDatabase(): JsPromise = js(
    """new Promise(function (resolve, reject) {
    if (typeof indexedDB === 'undefined') {
        throw new Error('this page has no IndexedDB');
    }
    var request = indexedDB.open('system1', 1);
    request.onupgradeneeded = function () {
        request.result.createObjectStore('entries');
        request.result.createObjectStore('contents');
    };
    request.onsuccess = function () {
        resolve(request.result);
    };
    request.onerror = function () {
        reject(request.error);
    };
})""",
)

internal fun readFolder(
    database: FolderDatabase,
    folder: String,
): JsPromise = js(
    """new Promise(function (resolve, reject) {
    var range = IDBKeyRange.bound([folder], [folder, []]);
    var transaction = database.transaction(['entries', 'contents'], 'readonly');
    var entries = transaction.objectStore('entries').getAll(range);
    var contents = transaction.objectStore('contents').getAll(range);
    var contentKeys = transaction.objectStore('contents').getAllKeys(range);
    transaction.oncomplete = function () {
        resolve({
            entries: entries.result,
            contents: contents.result.map(function (bytes, index) {
                return { inode: contentKeys.result[index][1], bytes: bytes };
            })
        });
    };
    transaction.onabort = function () {
        reject(transaction.error);
    };
})""",
)

internal fun writeFolder(
    database: FolderDatabase,
    folder: String,
    changes: FolderChanges,
): JsPromise = js(
    """new Promise(function (resolve, reject) {
    var transaction = database.transaction(['entries', 'contents'], 'readwrite');
    transaction.oncomplete = function () {
        resolve(null);
    };
    transaction.onabort = function () {
        reject(transaction.error || new Error('the browser aborted the save'));
    };
    try {
        var entries = transaction.objectStore('entries');
        var contents = transaction.objectStore('contents');
        entries['delete'](IDBKeyRange.bound([folder], [folder, []]));
        changes.entries.forEach(function (entry) {
            entries.put(entry, [folder, entry.path]);
        });
        changes.removedInodes.forEach(function (inode) {
            contents['delete']([folder, inode]);
        });
        changes.contents.forEach(function (content) {
            contents.put(content.bytes.slice(), [folder, content.inode]);
        });
    } catch (error) {
        reject(error);
        transaction.abort();
    }
})""",
)
