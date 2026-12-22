package io.github.charlietap.chasm.system1.internal

import io.github.charlietap.chasm.system1.fixture.collectUntil
import io.github.charlietap.chasm.system1.fixture.descriptorEntry
import io.github.charlietap.chasm.system1.fixture.descriptorTable
import io.github.charlietap.chasm.system1.fixture.fakeStream
import kotlinx.coroutines.test.runTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class CleanerRegistrationTest {

    @Test
    fun `the platform cleaner releases a collected owner`() = runTest {

        val stream = fakeStream()

        registerWithPlatformCleaner(Any(), DescriptorRelease(descriptorTable(descriptorEntry(stream))))

        assertTrue(collectUntil { stream.closeCount == 1 })
    }

    @Test
    fun `the reference queue releases every collected owner`() = runTest {

        val cleaner = ReferenceQueueCleaner()
        val first = fakeStream()
        val second = fakeStream()

        cleaner.register(Any(), DescriptorRelease(descriptorTable(descriptorEntry(first))))
        cleaner.register(Any(), DescriptorRelease(descriptorTable(descriptorEntry(second))))

        assertTrue(collectUntil { first.closeCount + second.closeCount == 2 })
        assertEquals(listOf(1, 1), listOf(first.closeCount, second.closeCount))
    }
}
