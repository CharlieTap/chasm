package io.github.charlietap.chasm.parallel.coroutines

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelTaskScope
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class CoroutineParallelTaskExecutor(
    private val dispatcher: CoroutineDispatcher,
) : ParallelTaskExecutor {

    override val parallelism: Int = availableParallelProcessors()

    override suspend fun <T> execute(tasks: List<ParallelTaskScope.() -> T>): List<T> {

        if (tasks.size == 1) {
            val context = currentCoroutineContext()
            return listOf(tasks.single()(ParallelTaskScope(context::ensureActive)))
        }

        return executeConcurrently(tasks)
    }

    private suspend fun <T> executeConcurrently(tasks: List<ParallelTaskScope.() -> T>): List<T> = coroutineScope {
        tasks.map { task ->
            async(dispatcher) {
                val context = coroutineContext
                task(ParallelTaskScope(context::ensureActive))
            }
        }.awaitAll()
    }
}

@InternalChasmApi
val DefaultCoroutineParallelTaskExecutor: ParallelTaskExecutor = CoroutineParallelTaskExecutor(Dispatchers.Default)
