package io.github.charlietap.chasm.system1.fixture

import com.sun.management.ThreadMXBean
import java.lang.management.ManagementFactory

internal inline fun allocatedBytes(
    calls: Int,
    operation: () -> Unit,
): Long {

    val threads = ManagementFactory.getThreadMXBean() as ThreadMXBean
    val before = threads.currentThreadAllocatedBytes

    repeat(calls) {
        operation()
    }

    return threads.currentThreadAllocatedBytes - before
}
