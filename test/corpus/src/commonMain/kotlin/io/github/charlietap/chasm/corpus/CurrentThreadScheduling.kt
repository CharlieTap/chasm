package io.github.charlietap.chasm.corpus

interface CurrentThreadScheduling {

    fun raisePriority()

    fun priority(): Int
}
