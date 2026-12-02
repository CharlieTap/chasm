package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.chasm.parallel.coroutines.CallerParticipatingParallelTaskExecutor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore

@InternalChasmApi
val compileExecutor: ParallelTaskExecutor = CallerParticipatingParallelTaskExecutor(
    dispatcher = Dispatchers.Default,
    permits = Semaphore(minOf(MAXIMUM_COMPILE_WORKERS, availableParallelProcessors())),
)

private const val MAXIMUM_COMPILE_WORKERS = 6
