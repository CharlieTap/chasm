package io.github.charlietap.chasm.compiler.driver

import io.github.charlietap.chasm.InternalChasmApi
import io.github.charlietap.chasm.parallel.ParallelPlatform
import io.github.charlietap.chasm.parallel.ParallelTaskExecutor
import io.github.charlietap.chasm.parallel.ParallelismPolicy
import io.github.charlietap.chasm.parallel.availableParallelProcessors
import io.github.charlietap.chasm.parallel.coroutines.CallerParticipatingParallelTaskExecutor
import io.github.charlietap.chasm.parallel.parallelPlatform
import kotlinx.coroutines.Dispatchers

@InternalChasmApi
val compileExecutor: ParallelTaskExecutor = CallerParticipatingParallelTaskExecutor(
    dispatcher = Dispatchers.Default,
    parallelism = minOf(
        if (parallelPlatform == ParallelPlatform.ANDROID) ANDROID_COMPILE_WORKERS else JVM_COMPILE_WORKERS,
        availableParallelProcessors(),
    ),
)

@InternalChasmApi
val compileDecodePolicy: ParallelismPolicy = when (parallelPlatform) {
    ParallelPlatform.ANDROID -> ParallelismPolicy(minimumWork = 400 * 1024L, workPerWorker = 48 * 1024L, minimumWorkers = 4)
    else -> ParallelismPolicy(minimumWork = 24 * 1024L, workPerWorker = 8 * 1024L)
}

private const val ANDROID_COMPILE_WORKERS = 6
private const val JVM_COMPILE_WORKERS = 16
