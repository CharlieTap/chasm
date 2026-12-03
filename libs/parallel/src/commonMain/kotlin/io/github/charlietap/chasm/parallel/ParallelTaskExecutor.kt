package io.github.charlietap.chasm.parallel

import io.github.charlietap.chasm.InternalChasmApi

@InternalChasmApi
fun interface ParallelTaskScope {

    fun ensureActive()
}

@InternalChasmApi
interface ParallelTaskExecutor {

    val parallelism: Int

    /** Executes [tasks] and returns their results in the same order. */
    suspend fun <T> execute(tasks: List<ParallelTaskScope.() -> T>): List<T>
}

/** Runs [worker] [count] times in parallel. */
@InternalChasmApi
suspend fun <T> ParallelTaskExecutor.executeWorkers(
    count: Int,
    worker: ParallelTaskScope.() -> T,
): List<T> = execute(List(count) { worker })
