package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.parallel.ParallelPlatform
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.chasm.parallel.coroutines.CallerParticipatingParallelTaskExecutor
import io.github.charlietap.chasm.parallel.parallelPlatform
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Semaphore

@InternalChasmApi
val compileExecutor: ParallelTaskExecutor = CallerParticipatingParallelTaskExecutor(
    dispatcher = Dispatchers.Default,
    permits = Semaphore(
        minOf(
            if (parallelPlatform == ParallelPlatform.ANDROID) ANDROID_COMPILE_WORKERS else JVM_COMPILE_WORKERS,
            availableParallelProcessors(),
        ),
    ),
)

private const val ANDROID_COMPILE_WORKERS = 6
private const val JVM_COMPILE_WORKERS = 16
