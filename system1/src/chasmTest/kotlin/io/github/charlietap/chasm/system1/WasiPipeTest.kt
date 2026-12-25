@file:OptIn(ExperimentalCoroutinesApi::class)

package io.github.charlietap.chasm.system1

import io.github.charlietap.chasm.system1.fixture.guestReads
import io.github.charlietap.chasm.system1.fixture.guestWrites
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class WasiPipeTest {

    @Test
    fun `read returns what the guest wrote before it closed and then the end`() = runTest {

        val pipe = WasiPipe()
        pipe.attachGuestWriter(this)
        val _ = pipe.guestWrites(byteArrayOf(1, 2, 3))
        pipe.closeGuestEnd()

        val destination = ByteArray(8)
        val first = pipe.read(destination)
        val second = pipe.read(destination)

        assertEquals(listOf(3, -1), listOf(first, second))
        assertContentEquals(byteArrayOf(1, 2, 3, 0, 0, 0, 0, 0), destination)
    }

    @Test
    fun `read suspends until the guest writes`() = runTest {

        val pipe = WasiPipe()
        val destination = ByteArray(4)

        val read = async { pipe.read(destination, offset = 1, length = 2) }
        runCurrent()
        val waited = read.isActive
        val _ = pipe.guestWrites(byteArrayOf(7, 8, 9))

        assertTrue(waited)
        assertEquals(2, read.await())
        assertContentEquals(byteArrayOf(0, 7, 8, 0), destination)
    }

    @Test
    fun `write larger than the capacity finishes once a reader drains it`() = runTest {

        val pipe = WasiPipe(capacity = 4)
        val source = ByteArray(10) { index -> index.toByte() }

        val write = async { pipe.write(source) }
        runCurrent()
        val waited = write.isActive
        val received = ArrayList<Byte>()
        while (received.size < source.size) {
            received += pipe.guestReads(3).toList()
            runCurrent()
        }

        assertTrue(waited)
        assertEquals(10, write.await())
        assertEquals(source.toList(), received)
    }

    @Test
    fun `bytes that cross three segments arrive in order`() = runTest {

        val pipe = WasiPipe()
        val source = ByteArray(20_000) { index -> (index % 251).toByte() }

        val written = pipe.write(source)
        val received = pipe.guestReads(20_000)

        assertEquals(20_000, written)
        assertContentEquals(source, received)
    }

    @Test
    fun `write returns the count it moved when the guest closes its end`() = runTest {

        val pipe = WasiPipe(capacity = 4)
        pipe.attachGuestReader(this)

        val first = pipe.write(byteArrayOf(1, 2, 3))
        val suspended = async { pipe.write(byteArrayOf(4, 5)) }
        runCurrent()
        pipe.closeGuestEnd()
        val interrupted = suspended.await()
        val last = pipe.write(byteArrayOf(6))

        assertEquals(listOf(3, 1, 0), listOf(first, interrupted, last))
    }

    @Test
    fun `zero length calls return at once`() = runTest {

        val empty = WasiPipe()
        val full = WasiPipe(capacity = 1)
        val _ = full.write(byteArrayOf(1))

        assertEquals(0, empty.read(ByteArray(0)))
        assertEquals(0, empty.tryRead(ByteArray(0)))
        assertEquals(0, full.write(ByteArray(0)))
    }

    @Test
    fun `tryRead never waits`() = runTest {

        val pipe = WasiPipe()
        pipe.attachGuestWriter(this)
        val destination = ByteArray(2)

        val empty = pipe.tryRead(destination)
        val _ = pipe.guestWrites(byteArrayOf(5))
        val pending = pipe.tryRead(destination)
        pipe.closeGuestEnd()
        val closed = pipe.tryRead(destination)

        assertEquals(listOf(0, 1, -1), listOf(empty, pending, closed))
    }

    @Test
    fun `every byte crosses between two threads in order`() = runTest {

        val pipe = WasiPipe(capacity = 7)
        val size = 1 shl 20

        val corrupted = withContext(Dispatchers.Default) {

            launch {
                val source = ByteArray(size) { index -> index.toByte() }
                val _ = pipe.write(source)
            }

            var next = 0
            var corrupted = false
            while (next < size) {
                val received = pipe.guestReads(64)
                received.forEach { byte ->
                    corrupted = corrupted || byte != next.toByte()
                    next++
                }
                if (received.isEmpty()) {
                    yield()
                }
            }
            corrupted
        }

        assertFalse(corrupted)
    }

    @Test
    fun `the host uses one end of a pipe`() = runTest {

        val written = WasiPipe()
        val _ = written.write(byteArrayOf(1))
        val read = WasiPipe()
        val _ = read.tryRead(ByteArray(1))

        assertFailsWith<IllegalStateException> { written.read(ByteArray(1)) }
        assertFailsWith<IllegalStateException> { read.write(ByteArray(1)) }
    }

    @Test
    fun `a second host call while one is suspended throws`() = runTest {

        val pipe = WasiPipe(capacity = 1)
        val suspended = async { pipe.write(ByteArray(2)) }
        runCurrent()

        assertFailsWith<IllegalStateException> { pipe.write(ByteArray(1)) }
        suspended.cancel()
    }

    @Test
    fun `a pipe belongs to one owner and one direction`() {

        val owner = Any()
        val pipe = WasiPipe()
        pipe.attachGuestReader(owner)

        assertFailsWith<IllegalStateException> { pipe.attachGuestReader(Any()) }
        assertFailsWith<IllegalStateException> { pipe.attachGuestWriter(owner) }
    }

    @Test
    fun `a pipe that is two outputs ends when both are closed`() = runTest {

        val pipe = WasiPipe()
        pipe.attachGuestWriter(this)
        pipe.attachGuestWriter(this)

        pipe.closeGuestEnd()
        val first = pipe.tryRead(ByteArray(1))
        pipe.closeGuestEnd()
        val second = pipe.tryRead(ByteArray(1))

        assertEquals(listOf(0, -1), listOf(first, second))
    }

    @Test
    fun `a pipe needs room for a byte`() {
        assertFailsWith<IllegalArgumentException> { WasiPipe(capacity = 0) }
    }

    @Test
    fun `a range outside the array throws and leaves the pipe usable`() = runTest {

        val pipe = WasiPipe()

        assertFailsWith<IllegalArgumentException> { pipe.write(ByteArray(8192), length = 8193) }
        assertFailsWith<IllegalArgumentException> { pipe.write(ByteArray(2), offset = -1) }
        val written = pipe.write(byteArrayOf(1, 2, 3), offset = 1)

        assertEquals(2, written)
        assertContentEquals(byteArrayOf(2, 3), pipe.guestReads(8))
    }

    @Test
    fun `close ends the host's own suspended write`() = runTest {

        val pipe = WasiPipe(capacity = 2)
        val write = async { pipe.write(ByteArray(5)) }
        runCurrent()

        pipe.close()

        assertEquals(2, write.await())
        assertEquals(0, pipe.write(ByteArray(1)))
    }

    @Test
    fun `the guest sees the end only after the host's running write has finished`() = runTest {

        val pipe = WasiPipe(capacity = 2)
        val write = async { pipe.write(ByteArray(5)) }
        runCurrent()

        pipe.close()
        val closedDuringWrite = pipe.hostClosed
        runCurrent()

        assertFalse(closedDuringWrite)
        assertTrue(pipe.hostClosed)
        assertEquals(2, write.await())
    }
}
