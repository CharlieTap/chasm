package io.github.charlietap.chasm.system1.fixture

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

internal expect fun collectGarbage()

internal suspend fun collectUntil(
    attempts: Int = 100,
    condition: () -> Boolean,
): Boolean {
    return withContext(Dispatchers.Default) {

        var attempt = 0
        while (!condition() && attempt < attempts) {
            collectGarbage()
            delay(10)
            attempt++
        }

        condition()
    }
}
