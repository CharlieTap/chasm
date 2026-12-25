package io.github.charlietap.chasm.wasi.internal.storage

import io.github.charlietap.chasm.wasi.internal.Uint8Array
import kotlin.js.JsAny
import kotlin.js.JsArray
import kotlin.js.JsNumber
import kotlin.js.js

internal external interface EntryRecord : JsAny {
    val path: String
    val type: Int
    val inode: Double
    val target: String
    val accessTime: String
    val modificationTime: String
    val changeTime: String
}

internal external interface ContentRecord : JsAny {
    val inode: Double
    val bytes: Uint8Array
}

internal external interface FolderRecords : JsAny {
    val entries: JsArray<EntryRecord>
    val contents: JsArray<ContentRecord>
}

internal external interface FolderChanges : JsAny

internal fun entryRecord(
    path: String,
    type: Int,
    inode: Double,
    target: String,
    accessTime: String,
    modificationTime: String,
    changeTime: String,
): EntryRecord = js(
    """({
    path: path,
    type: type,
    inode: inode,
    target: target,
    accessTime: accessTime,
    modificationTime: modificationTime,
    changeTime: changeTime
})""",
)

internal fun contentRecord(
    inode: Double,
    bytes: Uint8Array,
): ContentRecord = js("({ inode: inode, bytes: bytes })")

internal fun folderChanges(
    entries: JsArray<EntryRecord>,
    contents: JsArray<ContentRecord>,
    removedInodes: JsArray<JsNumber>,
): FolderChanges = js("({ entries: entries, contents: contents, removedInodes: removedInodes })")
