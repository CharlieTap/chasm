package io.github.charlietap.chasm.integration

import kotlinx.coroutines.asCoroutineDispatcher
import java.util.concurrent.Executors
import kotlin.coroutines.CoroutineContext

private const val THREAD_NAME = "engine"
private const val STACK_BYTES = 32L shl 20

actual val engineContext: CoroutineContext = Executors
    .newSingleThreadExecutor { task -> Thread(null, task, THREAD_NAME, STACK_BYTES) }
    .asCoroutineDispatcher()
