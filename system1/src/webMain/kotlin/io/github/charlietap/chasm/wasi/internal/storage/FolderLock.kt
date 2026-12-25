package io.github.charlietap.chasm.wasi.internal.storage

import io.github.charlietap.chasm.wasi.internal.JsPromise
import kotlin.js.JsAny
import kotlin.js.js

internal external interface FolderLock : JsAny {

    val released: JsPromise

    fun release()
}

internal fun requestFolderLock(folder: String): JsPromise = js(
    """new Promise(function (resolve, reject) {
    if (typeof navigator === 'undefined' || !navigator.locks) {
        throw new Error('this page has no Web Locks');
    }
    var markReleased;
    var released = new Promise(function (resolveReleased) {
        markReleased = resolveReleased;
    });
    navigator.locks.request('system1:' + folder, { ifAvailable: true }, function (lock) {
        if (lock === null) {
            resolve(null);
            return undefined;
        }
        return new Promise(function (release) {
            resolve({ release: release, released: released });
        });
    }).then(markReleased, reject);
})""",
)
