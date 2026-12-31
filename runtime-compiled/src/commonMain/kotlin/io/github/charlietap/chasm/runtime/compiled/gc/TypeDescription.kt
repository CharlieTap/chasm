package io.github.charlietap.chasm.runtime.compiled.gc

internal interface TypeDescription {

    val key: String

    val layout: StorageLayout?
}
