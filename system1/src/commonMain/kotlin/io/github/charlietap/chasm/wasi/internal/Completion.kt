package io.github.charlietap.chasm.wasi.internal

import kotlin.jvm.JvmInline

@JvmInline
internal value class Completion(val word: Long) {

    constructor(errno: Errno) : this(-errno.code.toLong())

    val failed: Boolean
        get() {
            return word < 0
        }

    val errno: Errno
        get() {
            return Errno.entries[(-word).toInt()]
        }
}
