package io.github.charlietap.chasm.bindgen

internal class HostFailures {

    private var failure: Throwable? = null

    fun add(throwable: Throwable) {
        failure = failure ?: throwable
    }

    fun rethrow() {

        val thrown = failure ?: return
        failure = null

        throw thrown
    }
}
